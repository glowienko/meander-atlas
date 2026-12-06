package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.places.BoundingBox;
import com.meanderatlas.atlas.domain.places.PlaceQueryFilter;
import com.meanderatlas.atlas.domain.places.PlaceRepository;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.atlas.domain.places.StoredPlace;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlaceRepository implements PlaceRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final JdbcPlaceMembershipRepository membershipRepository;

    JdbcPlaceRepository(
            NamedParameterJdbcTemplate jdbcTemplate,
            JdbcPlaceMembershipRepository membershipRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.membershipRepository = membershipRepository;
    }

    @Override
    public List<StoredPlace> findPlaces(UserId userId, PlaceQueryFilter filter) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId.value());
        Stream.Builder<String> predicates = Stream.builder();
        predicates.add("p.user_id = :userId");
        predicates.add("p.geom IS NOT NULL");
        AtlasPlaceFilterSql.appendCommonPredicates(
                predicates,
                params,
                filter.q(),
                filter.derivedRole(),
                filter.categories(),
                filter.lists());
        appendPlaceSpecificPredicates(predicates, params, filter);

        String sql =
                """
                SELECT
                    p.id,
                    p.canonical_name,
                    ST_Y(p.geom) AS lat,
                    ST_X(p.geom) AS lng,
                    p.category,
                    p.subcategory,
                    p.category_source,
                    p.derived_role,
                    COALESCE(pvs.status, 'UNVISITED') AS visit_status,
                    pvs.source AS visit_source,
                    COALESCE(pvs.visit_count, 0) AS visit_count,
                    pvs.first_visited_at,
                    pvs.last_visited_at,
                    p.country_code,
                    p.admin1_id,
                    rb.code AS admin1_code,
                    rb.name AS admin1_name,
                    p.city_name,
                    p.coord_source,
                    p.photo_url,
                    p.personal_note
                FROM places p
                LEFT JOIN place_visit_state pvs ON pvs.place_id = p.id
                LEFT JOIN region_boundaries rb ON rb.id = p.admin1_id
                WHERE %s
                ORDER BY p.canonical_name ASC, p.id ASC
                """
                        .formatted(predicates.build().collect(Collectors.joining("\n  AND ")));
        List<StoredPlace> rows =
                jdbcTemplate.query(sql, params, JdbcPlaceRepository::mapStoredPlace);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<PlaceId, List<StoredMembership>> membershipsByPlace =
                membershipRepository.loadMemberships(
                        rows.stream().map(place -> place.id().value()).toList());
        return rows.stream()
                .map(place ->
                        place.withMemberships(
                                membershipsByPlace.getOrDefault(place.id(), List.of())))
                .toList();
    }

    @Override
    public boolean existsPlaceForUser(UserId userId, PlaceId placeId) {
        Boolean exists =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS(
                            SELECT 1 FROM places
                            WHERE id = :placeId
                              AND user_id = :userId
                        )
                        """,
                        Map.of("placeId", placeId.value(), "userId", userId.value()),
                        Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public Set<PlaceId> findOwnedPlaceIds(UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return Set.of();
        }
        List<UUID> rawIds = placeIds.stream().map(PlaceId::value).toList();
        return jdbcTemplate
                .query(
                        """
                        SELECT id FROM places
                        WHERE user_id = :userId
                          AND id = ANY(:placeIds)
                        """,
                        new MapSqlParameterSource()
                                .addValue("userId", userId.value())
                                .addValue("placeIds", JdbcRowReaders.uuidArray(rawIds)),
                        (rs, _) -> new PlaceId(JdbcRowReaders.requiredUuid(rs, "id")))
                .stream()
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void updateManualCategory(
            UserId userId, PlaceId placeId, PlaceCategory category, @Nullable String subcategory) {
        jdbcTemplate.update(
                """
                UPDATE places
                SET category = :category,
                    subcategory = :subcategory,
                    category_source = 'MANUAL',
                    updated_at = now()
                WHERE id = :placeId
                  AND user_id = :userId
                """,
                new MapSqlParameterSource()
                        .addValue("placeId", placeId.value())
                        .addValue("userId", userId.value())
                        .addValue("category", category.name())
                        .addValue("subcategory", subcategory, Types.VARCHAR));
    }

    @Override
    public void updatePersonalNote(UserId userId, PlaceId placeId, @Nullable String personalNote) {
        jdbcTemplate.update(
                """
                UPDATE places
                SET personal_note = :personalNote,
                    updated_at = now()
                WHERE id = :placeId
                  AND user_id = :userId
                """,
                new MapSqlParameterSource()
                        .addValue("placeId", placeId.value())
                        .addValue("userId", userId.value())
                        .addValue("personalNote", personalNote, Types.VARCHAR));
    }

    @Override
    public boolean deletePlace(UserId userId, PlaceId placeId) {
        return jdbcTemplate.update(
                        """
                        DELETE FROM places
                        WHERE id = :placeId
                          AND user_id = :userId
                        """,
                        Map.of("placeId", placeId.value(), "userId", userId.value()))
                > 0;
    }

    @Override
    public int deletePlaces(UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return 0;
        }
        List<UUID> rawIds = placeIds.stream().map(PlaceId::value).distinct().toList();
        return jdbcTemplate.update(
                """
                DELETE FROM places
                WHERE user_id = :userId
                  AND id = ANY(:placeIds)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("placeIds", JdbcRowReaders.uuidArray(rawIds)));
    }

    private static void appendPlaceSpecificPredicates(
            Stream.Builder<String> predicates,
            MapSqlParameterSource params,
            PlaceQueryFilter filter) {
        VisitStatus visitStatus = filter.visitStatus();
        if (visitStatus == VisitStatus.UNVISITED) {
            predicates.add("(pvs.status IS NULL OR pvs.status = 'UNVISITED')");
        } else if (visitStatus != null) {
            params.addValue("visitStatus", visitStatus.name());
            predicates.add("pvs.status = :visitStatus");
        }
        if (filter.countryCode() != null) {
            params.addValue("countryCode", filter.countryCode());
            predicates.add("p.country_code = :countryCode");
        }
        if (filter.admin1Id() != null) {
            params.addValue("admin1Id", filter.admin1Id());
            predicates.add("p.admin1_id = :admin1Id");
        }
        BoundingBox bbox = filter.bbox();
        if (bbox != null) {
            params.addValue("minLng", bbox.minLng())
                    .addValue("minLat", bbox.minLat())
                    .addValue("maxLng", bbox.maxLng())
                    .addValue("maxLat", bbox.maxLat());
            predicates.add(
                    bbox.crossesAntimeridian()
                            ? "(p.geom && ST_MakeEnvelope(:minLng, :minLat, 180.0, :maxLat, 4326)"
                                    + " OR p.geom && ST_MakeEnvelope(-180.0, :minLat, :maxLng, :maxLat, 4326))"
                            : "p.geom && ST_MakeEnvelope(:minLng, :minLat, :maxLng, :maxLat, 4326)");
        }
    }

    private static StoredPlace mapStoredPlace(ResultSet rs, int rowNum) throws SQLException {
        String rawVisitSource = rs.getString("visit_source");
        return new StoredPlace(
                new PlaceId(JdbcRowReaders.requiredUuid(rs, "id")),
                JdbcRowReaders.requiredString(rs, "canonical_name"),
                new GeoPoint(rs.getDouble("lat"), rs.getDouble("lng")),
                PlaceCategory.valueOf(JdbcRowReaders.requiredString(rs, "category")),
                rs.getString("subcategory"),
                CategorySource.valueOf(JdbcRowReaders.requiredString(rs, "category_source")),
                DerivedRole.valueOf(JdbcRowReaders.requiredString(rs, "derived_role")),
                VisitStatus.valueOf(JdbcRowReaders.requiredString(rs, "visit_status")),
                rawVisitSource == null ? null : VisitSource.valueOf(rawVisitSource),
                rs.getInt("visit_count"),
                JdbcRowReaders.nullableInstant(rs, "first_visited_at"),
                JdbcRowReaders.nullableInstant(rs, "last_visited_at"),
                rs.getString("country_code"),
                rs.getObject("admin1_id", UUID.class),
                rs.getString("admin1_code"),
                rs.getString("admin1_name"),
                rs.getString("city_name"),
                CoordSource.valueOf(JdbcRowReaders.requiredString(rs, "coord_source")),
                rs.getString("photo_url"),
                rs.getString("personal_note"),
                List.of());
    }
}
