package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.places.HeuristicCategoryUpdate;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentRepository;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentTarget;
import com.meanderatlas.atlas.domain.places.PlaceEnrichmentUpdate;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlaceEnrichmentRepository implements PlaceEnrichmentRepository {

    private static final String APPLY_PLACE_ENRICHMENT_SQL =
            """
            WITH target_geom AS (
                SELECT
                    p.id,
                    p.country_code AS existing_country_code,
                    p.admin1_id AS existing_admin1_id,
                    (:upgradeCoordinates
                     AND (p.coord_source = 'TAKEOUT_S2_APPROX' OR p.coord_source IS NULL))
                        AS can_upgrade_coords,
                    CASE
                        WHEN :upgradeCoordinates
                             AND (p.coord_source = 'TAKEOUT_S2_APPROX' OR p.coord_source IS NULL)
                            THEN ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)
                        ELSE p.geom
                    END AS next_geom
                FROM places p
                WHERE p.id = CAST(:placeId AS uuid)
                  AND p.user_id = CAST(:userId AS uuid)
            ),
            resolved_country AS (
                SELECT
                    tg.id,
                    tg.can_upgrade_coords,
                    tg.next_geom,
                    tg.existing_admin1_id,
                    CASE
                        WHEN tg.can_upgrade_coords
                            THEN COALESCE(%s, tg.existing_country_code)
                        ELSE tg.existing_country_code
                    END AS next_country_code
                FROM target_geom tg
            )
            UPDATE places p
            SET canonical_name = COALESCE(CAST(:upgradedCanonicalName AS TEXT), p.canonical_name),
                geom = rc.next_geom,
                coord_source = CASE
                    WHEN rc.can_upgrade_coords THEN 'OPEN_CATALOG'
                    ELSE p.coord_source
                END,
                osm_id = COALESCE(CAST(:osmId AS TEXT), p.osm_id),
                category = CASE
                    WHEN :upgradeCategory AND p.category_source <> 'MANUAL'
                        THEN CAST(:category AS TEXT)
                    ELSE p.category
                END,
                subcategory = CASE
                    WHEN :upgradeCategory AND p.category_source <> 'MANUAL'
                        THEN CAST(:subcategory AS TEXT)
                    ELSE p.subcategory
                END,
                category_source = CASE
                    WHEN :upgradeCategory AND p.category_source <> 'MANUAL'
                        THEN 'OPEN_CATALOG'
                    ELSE p.category_source
                END,
                derived_role = :derivedRole,
                country_code = rc.next_country_code,
                admin1_id = CASE
                    WHEN rc.can_upgrade_coords
                        THEN COALESCE(%s, rc.existing_admin1_id)
                    ELSE rc.existing_admin1_id
                END,
                city_name = COALESCE(NULLIF(p.city_name, ''), CAST(:cityName AS TEXT)),
                photo_url = COALESCE(NULLIF(p.photo_url, ''), CAST(:photoUrl AS TEXT)),
                opening_hours_json = COALESCE(
                    CAST(:openingHoursJson AS jsonb), p.opening_hours_json),
                updated_at = now()
            FROM resolved_country rc
            WHERE p.id = rc.id
            """
                    .formatted(
                            SpatialRegionSql.countryLookupSql("tg.next_geom"),
                            SpatialRegionSql.admin1LookupSql(
                                    "rc.next_geom", "rc.next_country_code"));

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcPlaceEnrichmentRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<PlaceId> findPlaceIdsNeedingEnrichment(
            UserId userId, @Nullable List<PlaceId> within) {
        return jdbcTemplate.query(
                """
                SELECT id
                FROM places
                WHERE user_id = :userId
                  AND geom IS NOT NULL
                  AND (:unrestricted OR id = ANY(:placeIds))
                  AND (
                      coord_source = 'TAKEOUT_S2_APPROX'
                      OR (
                          coord_source = 'TAKEOUT'
                          AND (category_source = 'HEURISTIC' OR photo_url IS NULL OR osm_id IS NULL)
                      )
                  )
                ORDER BY created_at ASC, id ASC
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("unrestricted", within == null)
                        .addValue(
                                "placeIds",
                                JdbcRowReaders.uuidArray(
                                        within == null
                                                ? List.of()
                                                : within.stream().map(PlaceId::value).toList())),
                (rs, _) -> new PlaceId(JdbcRowReaders.requiredUuid(rs, "id")));
    }

    @Override
    public List<PlaceEnrichmentTarget> findEnrichmentTargets(
            UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return List.of();
        }
        List<UUID> rawIds = placeIds.stream().map(PlaceId::value).toList();
        return jdbcTemplate.query(
                """
                SELECT id, canonical_name, ST_Y(geom) AS lat, ST_X(geom) AS lng,
                       coord_source, category, category_source, osm_id, photo_url,
                       country_code, city_name
                FROM places
                WHERE user_id = :userId
                  AND geom IS NOT NULL
                  AND id = ANY(:placeIds)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("placeIds", JdbcRowReaders.uuidArray(rawIds)),
                (rs, _) -> {
                    String rawCoordSource = rs.getString("coord_source");
                    CoordSource coordSource =
                            rawCoordSource == null
                                    ? CoordSource.TAKEOUT_S2_APPROX
                                    : CoordSource.valueOf(rawCoordSource);
                    return new PlaceEnrichmentTarget(
                            new PlaceId(JdbcRowReaders.requiredUuid(rs, "id")),
                            JdbcRowReaders.requiredString(rs, "canonical_name"),
                            new GeoPoint(rs.getDouble("lat"), rs.getDouble("lng")),
                            coordSource,
                            PlaceCategory.valueOf(JdbcRowReaders.requiredString(rs, "category")),
                            CategorySource.valueOf(
                                    JdbcRowReaders.requiredString(rs, "category_source")),
                            rs.getString("osm_id"),
                            rs.getString("photo_url"),
                            rs.getString("country_code"),
                            rs.getString("city_name"));
                });
    }

    @Override
    public void applyPlaceEnrichment(UserId userId, PlaceEnrichmentUpdate update) {
        GeoPoint coordinates = update.upgradedCoordinates();
        PlaceCategory category = update.upgradedCategory();
        jdbcTemplate.update(
                APPLY_PLACE_ENRICHMENT_SQL,
                new MapSqlParameterSource()
                        .addValue("placeId", update.placeId().value())
                        .addValue("userId", userId.value())
                        .addValue(
                                "upgradedCanonicalName",
                                update.upgradedCanonicalName(),
                                Types.VARCHAR)
                        .addValue("upgradeCoordinates", coordinates != null)
                        .addValue("lng", coordinates == null ? 0.0 : coordinates.longitude())
                        .addValue("lat", coordinates == null ? 0.0 : coordinates.latitude())
                        .addValue("osmId", update.osmId(), Types.VARCHAR)
                        .addValue("upgradeCategory", category != null)
                        .addValue(
                                "category",
                                category == null ? null : category.name(),
                                Types.VARCHAR)
                        .addValue("subcategory", update.upgradedSubcategory(), Types.VARCHAR)
                        .addValue("derivedRole", update.derivedRole().name())
                        .addValue("cityName", update.cityName(), Types.VARCHAR)
                        .addValue("photoUrl", update.photoUrl(), Types.VARCHAR)
                        .addValue("openingHoursJson", update.openingHoursJson(), Types.VARCHAR)
                        .addValue(
                                "coastalFallbackMeters", SpatialRegionSql.COASTAL_FALLBACK_METERS));
    }

    @Override
    public int updateHeuristicCategories(UserId userId, List<HeuristicCategoryUpdate> updates) {
        if (updates.isEmpty()) {
            return 0;
        }
        SqlParameterSource[] params =
                updates.stream()
                        .map(update ->
                                new MapSqlParameterSource()
                                        .addValue("id", update.placeId().value())
                                        .addValue("userId", userId.value())
                                        .addValue("category", update.category().name())
                                        .addValue(
                                                "subcategory", update.subcategory(), Types.VARCHAR))
                        .toArray(SqlParameterSource[]::new);
        int[] counts =
                jdbcTemplate.batchUpdate(
                        """
                        UPDATE places
                        SET category = :category,
                            subcategory = :subcategory,
                            updated_at = now()
                        WHERE id = :id
                          AND user_id = :userId
                          AND category = 'UNCATEGORIZED'
                          AND category_source = 'HEURISTIC'
                        """,
                        params);
        return Arrays.stream(counts).filter(count -> count > 0).sum();
    }
}
