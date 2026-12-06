package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate;
import com.meanderatlas.atlas.domain.places.TimelineMatchCandidate.MatchConfidence;
import com.meanderatlas.atlas.domain.places.TimelineMatchRepository;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTimelineMatchRepository implements TimelineMatchRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcTimelineMatchRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<TimelineMatchCandidate> findTimelineMatchCandidate(
            UserId userId,
            @Nullable String googlePlaceId,
            GeoPoint coordinates,
            double exactRadiusMeters,
            double triageMaxRadiusMeters) {
        return Optional.ofNullable(googlePlaceId)
                .flatMap(id -> findTimelineCandidateByGooglePlaceId(userId, id))
                .or(() ->
                        findTimelineCandidateByDistance(
                                userId, coordinates, exactRadiusMeters, triageMaxRadiusMeters));
    }

    @Override
    public void backfillGooglePlaceId(UserId userId, PlaceId placeId, String googlePlaceId) {
        jdbcTemplate.update(
                """
                UPDATE places p
                SET google_place_id = :googlePlaceId,
                    updated_at = now()
                WHERE p.id = :placeId
                  AND p.user_id = :userId
                  AND p.google_place_id IS NULL
                  AND NOT EXISTS (
                      SELECT 1 FROM places o
                      WHERE o.user_id = p.user_id
                        AND o.google_place_id = :googlePlaceId
                  )
                """,
                Map.of(
                        "placeId",
                        placeId.value(),
                        "userId",
                        userId.value(),
                        "googlePlaceId",
                        googlePlaceId));
    }

    private Optional<TimelineMatchCandidate> findTimelineCandidateByGooglePlaceId(
            UserId userId, String googlePlaceId) {
        return jdbcTemplate
                .query(
                        """
                        SELECT p.id, p.google_place_id,
                               pvs.status, pvs.source, pvs.visit_count,
                               pvs.first_visited_at, pvs.last_visited_at
                        FROM places p
                        LEFT JOIN place_visit_state pvs ON pvs.place_id = p.id
                        WHERE p.user_id = :userId
                          AND p.google_place_id = :googlePlaceId
                        LIMIT 1
                        """,
                        Map.of("userId", userId.value(), "googlePlaceId", googlePlaceId),
                        (rs, _) -> mapTimelineCandidate(rs, userId, MatchConfidence.EXACT))
                .stream()
                .findFirst();
    }

    private Optional<TimelineMatchCandidate> findTimelineCandidateByDistance(
            UserId userId,
            GeoPoint coordinates,
            double exactRadiusMeters,
            double triageMaxRadiusMeters) {
        return jdbcTemplate
                .query(
                        """
                        WITH target AS (
                            SELECT ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography AS geog
                        ),
                        candidates AS (
                            SELECT
                                p.id,
                                p.google_place_id,
                                pvs.status,
                                pvs.source,
                                pvs.visit_count,
                                pvs.first_visited_at,
                                pvs.last_visited_at,
                                ST_Distance(p.geom::geography, target.geog) AS distance_meters
                            FROM places p
                            CROSS JOIN target
                            LEFT JOIN place_visit_state pvs ON pvs.place_id = p.id
                            WHERE p.user_id = :userId
                              AND p.geom IS NOT NULL
                              AND ST_DWithin(p.geom::geography, target.geog, :triageMaxRadiusMeters)
                        )
                        SELECT id, google_place_id, status, source, visit_count,
                               first_visited_at, last_visited_at, distance_meters
                        FROM candidates
                        WHERE distance_meters <= :exactRadiusMeters
                           OR COALESCE(status, 'UNVISITED') = 'UNVISITED'
                        ORDER BY (distance_meters <= :exactRadiusMeters) DESC,
                                 distance_meters ASC,
                                 id ASC
                        LIMIT 1
                        """,
                        Map.of(
                                "userId",
                                userId.value(),
                                "lng",
                                coordinates.longitude(),
                                "lat",
                                coordinates.latitude(),
                                "exactRadiusMeters",
                                exactRadiusMeters,
                                "triageMaxRadiusMeters",
                                triageMaxRadiusMeters),
                        (rs, _) -> {
                            double distanceMeters = rs.getDouble("distance_meters");
                            MatchConfidence confidence =
                                    distanceMeters <= exactRadiusMeters
                                            ? MatchConfidence.EXACT
                                            : MatchConfidence.TRIAGE;
                            return mapTimelineCandidate(rs, userId, confidence);
                        })
                .stream()
                .findFirst();
    }

    private static TimelineMatchCandidate mapTimelineCandidate(
            ResultSet rs, UserId userId, MatchConfidence confidence) throws SQLException {
        PlaceId placeId = new PlaceId(JdbcRowReaders.requiredUuid(rs, "id"));
        PlaceVisitState visitState =
                JdbcPlaceVisitStateRepository.mapVisitStateColumns(rs, placeId, userId);
        return new TimelineMatchCandidate(
                placeId, rs.getString("google_place_id"), visitState, confidence);
    }
}
