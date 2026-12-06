package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.places.CanonicalPlaceMatchQuery;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.MatchedPlace;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceMergeUpdate;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlaceImportRepository implements PlaceImportRepository {

    private static final String INSERT_IMPORTED_PLACE_SQL =
            """
            WITH pt AS (
                SELECT ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geom
            ),
            resolved_country AS (
                SELECT
                    pt.geom,
                    COALESCE(%s, CAST(:fallbackCountryCode AS TEXT)) AS country_code
                FROM pt
            )
            INSERT INTO places (
                id,
                user_id,
                canonical_name,
                geom,
                coord_source,
                google_place_id,
                google_cid,
                category,
                subcategory,
                category_source,
                derived_role,
                country_code,
                admin1_id,
                city_name
            )
            SELECT
                CAST(:id AS uuid),
                CAST(:userId AS uuid),
                :canonicalName,
                rc.geom,
                :coordSource,
                CAST(:googlePlaceId AS TEXT),
                CAST(:googleCid AS BIGINT),
                :category,
                CAST(:subcategory AS TEXT),
                :categorySource,
                :derivedRole,
                rc.country_code,
                %s,
                CAST(:cityName AS TEXT)
            FROM resolved_country rc
            """
                    .formatted(
                            SpatialRegionSql.countryLookupSql("pt.geom"),
                            SpatialRegionSql.admin1LookupSql("rc.geom", "rc.country_code"));

    private static final String UPDATE_PLACE_AFTER_MERGE_SQL =
            """
            WITH target_geom AS (
                SELECT
                    p.id,
                    p.country_code AS existing_country_code,
                    p.admin1_id AS existing_admin1_id,
                    CASE
                        WHEN CAST(:upgradedCoordSource AS TEXT) IS NOT NULL
                            THEN ST_SetSRID(ST_MakePoint(:upgradedLng, :upgradedLat), 4326)
                        ELSE p.geom
                    END AS next_geom
                FROM places p
                WHERE p.id = CAST(:placeId AS uuid)
                  AND p.user_id = CAST(:userId AS uuid)
            ),
            resolved_country AS (
                SELECT
                    tg.id,
                    tg.next_geom,
                    tg.existing_admin1_id,
                    CASE
                        WHEN CAST(:upgradedCoordSource AS TEXT) IS NOT NULL
                            THEN COALESCE(
                                %s,
                                CAST(:fallbackCountryCode AS TEXT),
                                tg.existing_country_code
                            )
                        ELSE COALESCE(
                            tg.existing_country_code,
                            %s,
                            CAST(:fallbackCountryCode AS TEXT)
                        )
                    END AS next_country_code
                FROM target_geom tg
            )
            UPDATE places p
            SET geom = rc.next_geom,
                coord_source = COALESCE(CAST(:upgradedCoordSource AS TEXT), p.coord_source),
                derived_role = :derivedRole,
                category = COALESCE(CAST(:upgradedCategory AS TEXT), p.category),
                subcategory = CASE
                    WHEN CAST(:upgradedCategory AS TEXT) IS NOT NULL
                        THEN CAST(:upgradedSubcategory AS TEXT)
                    ELSE p.subcategory
                END,
                category_source = COALESCE(CAST(:upgradedCategorySource AS TEXT), p.category_source),
                google_place_id = CASE
                    WHEN p.google_place_id IS NULL
                         AND CAST(:googlePlaceId AS TEXT) IS NOT NULL
                         AND NOT EXISTS (
                             SELECT 1 FROM places o
                             WHERE o.user_id = p.user_id
                               AND o.google_place_id = CAST(:googlePlaceId AS TEXT)
                         )
                        THEN CAST(:googlePlaceId AS TEXT)
                    ELSE p.google_place_id
                END,
                google_cid = CASE
                    WHEN p.google_cid IS NULL
                         AND CAST(:googleCid AS BIGINT) IS NOT NULL
                         AND NOT EXISTS (
                             SELECT 1 FROM places o
                             WHERE o.user_id = p.user_id
                               AND o.google_cid = CAST(:googleCid AS BIGINT)
                         )
                        THEN CAST(:googleCid AS BIGINT)
                    ELSE p.google_cid
                END,
                country_code = rc.next_country_code,
                admin1_id = CASE
                    WHEN CAST(:upgradedCoordSource AS TEXT) IS NOT NULL
                        THEN COALESCE(%s, rc.existing_admin1_id)
                    ELSE COALESCE(rc.existing_admin1_id, %s)
                END,
                updated_at = now()
            FROM resolved_country rc
            WHERE p.id = rc.id
            """
                    .formatted(
                            SpatialRegionSql.countryLookupSql("tg.next_geom"),
                            SpatialRegionSql.countryLookupSql("tg.next_geom"),
                            SpatialRegionSql.admin1LookupSql(
                                    "rc.next_geom", "rc.next_country_code"),
                            SpatialRegionSql.admin1LookupSql(
                                    "rc.next_geom", "rc.next_country_code"));

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcPlaceImportRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<MatchedPlace> findCanonicalMatch(
            UserId userId, CanonicalPlaceMatchQuery query) {
        return Optional.ofNullable(query.googlePlaceId())
                .flatMap(id -> findByGooglePlaceId(userId, id))
                .or(() ->
                        Optional.ofNullable(query.googleCid())
                                .flatMap(cid -> findByGoogleCid(userId, cid)))
                .or(() ->
                        findBySpatialSimilarity(
                                userId,
                                query.coordinates(),
                                query.canonicalName(),
                                query.radiusMeters(),
                                query.minTrigramSimilarity()));
    }

    @Override
    public Optional<MatchedPlace> findByGoogleCid(UserId userId, long googleCid) {
        return jdbcTemplate
                .query(
                        """
                        SELECT id, category, category_source, coord_source, google_place_id, google_cid,
                               country_code, admin1_id
                        FROM places
                        WHERE user_id = :userId
                          AND google_cid = :googleCid
                        LIMIT 1
                        """,
                        Map.of("userId", userId.value(), "googleCid", googleCid),
                        JdbcPlaceImportRepository::mapMatchedPlace)
                .stream()
                .findFirst();
    }

    @Override
    public PlaceId insertImportedPlace(UserId userId, ImportedPlaceInsert insert) {
        PlaceOrigin origin = insert.origin();
        if (origin.coordSource() == CoordSource.GOOGLE_TEMP) {
            throw new IllegalArgumentException(
                    "GOOGLE_TEMP coordinates require explicit expiration TTL");
        }
        PlaceId id = PlaceId.random();
        ExternalPlaceIds externalIds = insert.externalIds();
        PlaceClassificationData classification = insert.classification();
        MapSqlParameterSource params =
                new MapSqlParameterSource()
                        .addValue("id", id.value())
                        .addValue("userId", userId.value())
                        .addValue("canonicalName", insert.canonicalName())
                        .addValue("lng", origin.coordinates().longitude())
                        .addValue("lat", origin.coordinates().latitude())
                        .addValue("coordSource", origin.coordSource().name())
                        .addValue("googlePlaceId", externalIds.googlePlaceId(), Types.VARCHAR)
                        .addValue("googleCid", externalIds.googleCid(), Types.BIGINT)
                        .addValue("category", classification.category().name())
                        .addValue("subcategory", classification.subcategory(), Types.VARCHAR)
                        .addValue("categorySource", classification.categorySource().name())
                        .addValue("derivedRole", insert.derivedRole().name())
                        .addValue(
                                "fallbackCountryCode", origin.fallbackCountryCode(), Types.VARCHAR)
                        .addValue("cityName", origin.cityName(), Types.VARCHAR)
                        .addValue(
                                "coastalFallbackMeters", SpatialRegionSql.COASTAL_FALLBACK_METERS);
        jdbcTemplate.update(INSERT_IMPORTED_PLACE_SQL, params);
        return id;
    }

    @Override
    public void updatePlaceAfterMerge(UserId userId, PlaceMergeUpdate update) {
        GeoPoint upgradedCoords = update.upgradedCoordinates();
        CoordSource upgradedCoordSource = update.upgradedCoordSource();
        PlaceClassificationData upgradedClassification = update.upgradedClassification();
        ExternalPlaceIds backfillIds = update.backfillIds();
        jdbcTemplate.update(
                UPDATE_PLACE_AFTER_MERGE_SQL,
                new MapSqlParameterSource()
                        .addValue("placeId", update.placeId().value())
                        .addValue("userId", userId.value())
                        .addValue("derivedRole", update.derivedRole().name())
                        .addValue(
                                "upgradedLng",
                                upgradedCoords == null ? 0.0 : upgradedCoords.longitude())
                        .addValue(
                                "upgradedLat",
                                upgradedCoords == null ? 0.0 : upgradedCoords.latitude())
                        .addValue(
                                "upgradedCoordSource",
                                upgradedCoordSource == null ? null : upgradedCoordSource.name(),
                                Types.VARCHAR)
                        .addValue(
                                "upgradedCategory",
                                upgradedClassification == null
                                        ? null
                                        : upgradedClassification.category().name(),
                                Types.VARCHAR)
                        .addValue(
                                "upgradedSubcategory",
                                upgradedClassification == null
                                        ? null
                                        : upgradedClassification.subcategory(),
                                Types.VARCHAR)
                        .addValue(
                                "upgradedCategorySource",
                                upgradedClassification == null
                                        ? null
                                        : upgradedClassification.categorySource().name(),
                                Types.VARCHAR)
                        .addValue("googlePlaceId", backfillIds.googlePlaceId(), Types.VARCHAR)
                        .addValue("googleCid", backfillIds.googleCid(), Types.BIGINT)
                        .addValue(
                                "fallbackCountryCode", update.fallbackCountryCode(), Types.VARCHAR)
                        .addValue(
                                "coastalFallbackMeters", SpatialRegionSql.COASTAL_FALLBACK_METERS));
    }

    private Optional<MatchedPlace> findByGooglePlaceId(UserId userId, String googlePlaceId) {
        return jdbcTemplate
                .query(
                        """
                        SELECT id, category, category_source, coord_source, google_place_id, google_cid,
                               country_code, admin1_id
                        FROM places
                        WHERE user_id = :userId
                          AND google_place_id = :googlePlaceId
                        LIMIT 1
                        """,
                        Map.of("userId", userId.value(), "googlePlaceId", googlePlaceId),
                        JdbcPlaceImportRepository::mapMatchedPlace)
                .stream()
                .findFirst();
    }

    private Optional<MatchedPlace> findBySpatialSimilarity(
            UserId userId,
            GeoPoint coordinates,
            String canonicalName,
            double radiusMeters,
            double minTrigramSimilarity) {
        return jdbcTemplate
                .query(
                        """
                        WITH target AS (
                            SELECT ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography AS geog
                        )
                        SELECT p.id, p.category, p.category_source, p.coord_source,
                               p.google_place_id, p.google_cid, p.country_code, p.admin1_id
                        FROM places p
                        CROSS JOIN target
                        WHERE p.user_id = :userId
                          AND p.geom IS NOT NULL
                          AND ST_DWithin(p.geom::geography, target.geog, :radiusMeters)
                          AND similarity(p.canonical_name, :canonicalName) >= :minSimilarity
                        ORDER BY ST_Distance(p.geom::geography, target.geog) ASC,
                                 similarity(p.canonical_name, :canonicalName) DESC,
                                 p.id ASC
                        LIMIT 1
                        """,
                        new MapSqlParameterSource()
                                .addValue("userId", userId.value())
                                .addValue("lng", coordinates.longitude())
                                .addValue("lat", coordinates.latitude())
                                .addValue("radiusMeters", radiusMeters)
                                .addValue("canonicalName", canonicalName)
                                .addValue("minSimilarity", minTrigramSimilarity),
                        JdbcPlaceImportRepository::mapMatchedPlace)
                .stream()
                .findFirst();
    }

    private static MatchedPlace mapMatchedPlace(ResultSet rs, int rowNum) throws SQLException {
        return new MatchedPlace(
                new PlaceId(JdbcRowReaders.requiredUuid(rs, "id")),
                PlaceCategory.valueOf(JdbcRowReaders.requiredString(rs, "category")),
                CategorySource.valueOf(JdbcRowReaders.requiredString(rs, "category_source")),
                CoordSource.valueOf(JdbcRowReaders.requiredString(rs, "coord_source")),
                rs.getString("google_place_id"),
                rs.getObject("google_cid", Long.class),
                rs.getString("country_code"),
                rs.getObject("admin1_id", UUID.class));
    }
}
