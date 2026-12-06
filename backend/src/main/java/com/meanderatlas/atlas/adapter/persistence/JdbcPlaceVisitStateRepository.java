package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.PlaceVisitState;
import com.meanderatlas.atlas.domain.places.PlaceVisitStateRepository;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlaceVisitStateRepository implements PlaceVisitStateRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcPlaceVisitStateRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<PlaceVisitState> findVisitState(UserId userId, PlaceId placeId) {
        return findVisitStates(userId, List.of(placeId)).stream().findFirst();
    }

    @Override
    public List<PlaceVisitState> findVisitStates(UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return List.of();
        }
        List<UUID> rawIds = placeIds.stream().map(PlaceId::value).toList();
        return jdbcTemplate.query(
                """
                SELECT place_id, user_id, status, source, visit_count, first_visited_at, last_visited_at
                FROM place_visit_state
                WHERE user_id = :userId
                  AND place_id = ANY(:placeIds)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("placeIds", JdbcRowReaders.uuidArray(rawIds)),
                (rs, _) -> {
                    PlaceId placeId = new PlaceId(JdbcRowReaders.requiredUuid(rs, "place_id"));
                    UserId rowUserId = new UserId(JdbcRowReaders.requiredUuid(rs, "user_id"));
                    return mapVisitStateColumns(rs, placeId, rowUserId);
                });
    }

    @Override
    public void upsertVisitStates(List<PlaceVisitState> states) {
        if (states.isEmpty()) {
            return;
        }
        SqlParameterSource[] params =
                states.stream()
                        .map(state ->
                                new MapSqlParameterSource()
                                        .addValue("placeId", state.placeId().value())
                                        .addValue("userId", state.userId().value())
                                        .addValue("status", state.status().name())
                                        .addValue(
                                                "source",
                                                state.source() == null
                                                        ? null
                                                        : state.source().name(),
                                                Types.VARCHAR)
                                        .addValue("visitCount", state.visitCount())
                                        .addValue(
                                                "firstVisitedAt",
                                                JdbcRowReaders.toOffsetDateTime(
                                                        state.firstVisitedAt()),
                                                Types.TIMESTAMP_WITH_TIMEZONE)
                                        .addValue(
                                                "lastVisitedAt",
                                                JdbcRowReaders.toOffsetDateTime(
                                                        state.lastVisitedAt()),
                                                Types.TIMESTAMP_WITH_TIMEZONE))
                        .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(
                """
                INSERT INTO place_visit_state
                    (place_id, user_id, status, source, visit_count, first_visited_at, last_visited_at, updated_at)
                VALUES
                    (CAST(:placeId AS uuid), CAST(:userId AS uuid), :status, CAST(:source AS text),
                     :visitCount, CAST(:firstVisitedAt AS timestamptz), CAST(:lastVisitedAt AS timestamptz), now())
                ON CONFLICT (place_id) DO UPDATE
                SET status = EXCLUDED.status,
                    source = EXCLUDED.source,
                    visit_count = EXCLUDED.visit_count,
                    first_visited_at = EXCLUDED.first_visited_at,
                    last_visited_at = EXCLUDED.last_visited_at,
                    updated_at = now()
                WHERE place_visit_state.user_id = EXCLUDED.user_id
                """,
                params);
    }

    static PlaceVisitState mapVisitStateColumns(ResultSet rs, PlaceId placeId, UserId userId)
            throws SQLException {
        String rawStatus = rs.getString("status");
        if (rawStatus == null) {
            return PlaceVisitState.unvisited(placeId, userId);
        }
        String rawSource = rs.getString("source");
        return new PlaceVisitState(
                placeId,
                userId,
                VisitStatus.valueOf(rawStatus),
                rawSource == null ? null : VisitSource.valueOf(rawSource),
                rs.getInt("visit_count"),
                JdbcRowReaders.nullableInstant(rs, "first_visited_at"),
                JdbcRowReaders.nullableInstant(rs, "last_visited_at"));
    }
}
