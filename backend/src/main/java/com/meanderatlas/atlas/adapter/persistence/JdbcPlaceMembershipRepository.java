package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.places.PlaceListMembershipTarget;
import com.meanderatlas.atlas.domain.places.PlaceMembershipRepository;
import com.meanderatlas.atlas.domain.places.PlaceMembershipUpsert;
import com.meanderatlas.atlas.domain.places.StoredMembership;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPlaceMembershipRepository implements PlaceMembershipRepository {

    private static final String KEEP_STRONGEST_LIST_KIND_SQL =
            """
            CASE
                WHEN %s > %s THEN EXCLUDED.list_kind
                ELSE place_memberships.list_kind
            END
            """
                    .formatted(
                            ListKindRankSql.rankOf("EXCLUDED.list_kind"),
                            ListKindRankSql.rankOf("place_memberships.list_kind"));

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcPlaceMembershipRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void upsertMembership(UserId userId, PlaceMembershipUpsert upsert) {
        jdbcTemplate.update(
                """
                INSERT INTO place_memberships (
                    id, place_id, user_id, list_name, list_kind,
                    note, tags, source_url, saved_at
                )
                VALUES (
                    CAST(:id AS uuid),
                    CAST(:placeId AS uuid),
                    CAST(:userId AS uuid),
                    :listName,
                    :listKind,
                    CAST(:note AS TEXT),
                    CAST(:tags AS TEXT),
                    CAST(:sourceUrl AS TEXT),
                    CAST(:savedAt AS timestamptz)
                )
                ON CONFLICT (place_id, list_name) DO UPDATE
                SET list_kind = %s,
                    note = COALESCE(EXCLUDED.note, place_memberships.note),
                    tags = COALESCE(EXCLUDED.tags, place_memberships.tags),
                    source_url = COALESCE(EXCLUDED.source_url, place_memberships.source_url),
                    saved_at = COALESCE(EXCLUDED.saved_at, place_memberships.saved_at)
                WHERE place_memberships.user_id = EXCLUDED.user_id
                """
                        .formatted(KEEP_STRONGEST_LIST_KIND_SQL),
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("placeId", upsert.placeId().value())
                        .addValue("userId", userId.value())
                        .addValue("listName", upsert.listName())
                        .addValue("listKind", upsert.listKind().name())
                        .addValue("note", upsert.note(), Types.VARCHAR)
                        .addValue("tags", upsert.tags(), Types.VARCHAR)
                        .addValue("sourceUrl", upsert.sourceUrl(), Types.VARCHAR)
                        .addValue(
                                "savedAt",
                                JdbcRowReaders.toOffsetDateTime(upsert.savedAt()),
                                Types.TIMESTAMP_WITH_TIMEZONE));
    }

    @Override
    public List<ListKind> findMembershipListKinds(PlaceId placeId) {
        return jdbcTemplate.query(
                """
                SELECT DISTINCT list_kind
                FROM place_memberships
                WHERE place_id = :placeId
                """,
                Map.of("placeId", placeId.value()),
                (rs, _) -> ListKind.valueOf(JdbcRowReaders.requiredString(rs, "list_kind")));
    }

    @Override
    public List<String> findNonReviewListNamesForPlaces(UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate
                .queryForList(
                        """
                        SELECT DISTINCT list_name
                        FROM place_memberships
                        WHERE user_id = :userId
                          AND place_id = ANY(:placeIds)
                          AND list_kind <> 'REVIEW'
                        ORDER BY list_name
                        """,
                        new MapSqlParameterSource()
                                .addValue("userId", userId.value())
                                .addValue(
                                        "placeIds",
                                        JdbcRowReaders.uuidArray(
                                                placeIds.stream().map(PlaceId::value).toList())),
                        String.class)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public int deleteNonReviewMemberships(
            UserId userId,
            List<PlaceId> placeIds,
            @Nullable String sourceListName,
            String excludedListName) {
        if (placeIds.isEmpty()) {
            return 0;
        }
        return jdbcTemplate.update(
                """
                DELETE FROM place_memberships
                WHERE user_id = :userId
                  AND place_id = ANY(:placeIds)
                  AND list_kind <> 'REVIEW'
                  AND list_name <> :excludedListName
                  AND (CAST(:sourceListName AS TEXT) IS NULL OR list_name = CAST(:sourceListName AS TEXT))
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue(
                                "placeIds",
                                JdbcRowReaders.uuidArray(
                                        placeIds.stream().map(PlaceId::value).toList()))
                        .addValue("sourceListName", sourceListName, Types.VARCHAR)
                        .addValue("excludedListName", excludedListName));
    }

    @Override
    public void bulkUpsertMemberships(
            UserId userId, List<PlaceId> placeIds, String listName, ListKind listKind) {
        if (placeIds.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch =
                placeIds.stream()
                        .map(placeId ->
                                new MapSqlParameterSource()
                                        .addValue("id", UUID.randomUUID())
                                        .addValue("placeId", placeId.value())
                                        .addValue("userId", userId.value())
                                        .addValue("listName", listName)
                                        .addValue("listKind", listKind.name()))
                        .toArray(SqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(
                """
                INSERT INTO place_memberships (
                    id, place_id, user_id, list_name, list_kind
                )
                VALUES (
                    CAST(:id AS uuid),
                    CAST(:placeId AS uuid),
                    CAST(:userId AS uuid),
                    :listName,
                    :listKind
                )
                ON CONFLICT (place_id, list_name) DO UPDATE
                SET list_kind = EXCLUDED.list_kind
                WHERE place_memberships.user_id = EXCLUDED.user_id
                """,
                batch);
    }

    @Override
    public void replaceNonReviewMemberships(
            UserId userId, PlaceId placeId, List<PlaceListMembershipTarget> targets) {
        if (targets.isEmpty()) {
            jdbcTemplate.update(
                    """
                    DELETE FROM place_memberships
                    WHERE user_id = :userId
                      AND place_id = :placeId
                      AND list_kind <> 'REVIEW'
                    """,
                    Map.of("userId", userId.value(), "placeId", placeId.value()));
            return;
        }
        String[] keepLists =
                targets.stream().map(PlaceListMembershipTarget::listName).toArray(String[]::new);
        jdbcTemplate.update(
                """
                DELETE FROM place_memberships pm
                WHERE pm.user_id = :userId
                  AND pm.place_id = :placeId
                  AND pm.list_kind <> 'REVIEW'
                  AND NOT EXISTS (
                      SELECT 1
                      FROM unnest(CAST(:keepLists AS text[])) AS keep(list_name)
                      WHERE keep.list_name = pm.list_name
                  )
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("placeId", placeId.value())
                        .addValue("keepLists", keepLists));
        targets.forEach(target ->
                upsertMembership(
                        userId,
                        new PlaceMembershipUpsert(
                                placeId,
                                target.listName(),
                                target.listKind(),
                                null,
                                null,
                                null,
                                null)));
        String[] keepKinds =
                targets.stream().map(target -> target.listKind().name()).toArray(String[]::new);
        jdbcTemplate.update(
                """
                UPDATE place_memberships pm
                SET list_kind = keep.list_kind
                FROM unnest(CAST(:keepLists AS text[]), CAST(:keepKinds AS text[]))
                     AS keep(list_name, list_kind)
                WHERE pm.user_id = :userId
                  AND pm.place_id = :placeId
                  AND pm.list_name = keep.list_name
                  AND pm.list_kind <> keep.list_kind
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("placeId", placeId.value())
                        .addValue("keepLists", keepLists)
                        .addValue("keepKinds", keepKinds));
    }

    @Override
    public List<StoredMembership> findMembershipsForPlace(UserId userId, PlaceId placeId) {
        return loadMemberships(List.of(placeId.value())).getOrDefault(placeId, List.of());
    }

    @Override
    public DerivedRole recomputeDerivedRole(UserId userId, PlaceId placeId) {
        recomputeDerivedRoles(userId, List.of(placeId));
        return Objects.requireNonNull(
                jdbcTemplate.queryForObject(
                        """
                        SELECT derived_role
                        FROM places
                        WHERE id = :placeId
                          AND user_id = :userId
                        """,
                        Map.of("placeId", placeId.value(), "userId", userId.value()),
                        (rs, _) ->
                                DerivedRole.valueOf(
                                        JdbcRowReaders.requiredString(rs, "derived_role"))));
    }

    @Override
    public void recomputeDerivedRoles(UserId userId, List<PlaceId> placeIds) {
        if (placeIds.isEmpty()) {
            return;
        }
        jdbcTemplate.update(
                """
                UPDATE places p
                SET derived_role = CASE
                        WHEN EXISTS (
                            SELECT 1
                            FROM place_memberships pm
                            WHERE pm.place_id = p.id
                              AND pm.list_kind = 'STARRED'
                        ) THEN CASE
                            WHEN p.category = 'HOTEL' THEN 'PREFERRED_HOTEL'
                            ELSE 'MUST_SEE'
                        END
                        WHEN EXISTS (
                            SELECT 1
                            FROM place_memberships pm
                            WHERE pm.place_id = p.id
                              AND pm.list_kind = 'FAVORITE'
                        ) THEN 'FAVORITE'
                        ELSE 'BACKLOG'
                    END,
                    updated_at = now()
                WHERE p.user_id = :userId
                  AND p.id = ANY(:placeIds)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue(
                                "placeIds",
                                JdbcRowReaders.uuidArray(
                                        placeIds.stream().map(PlaceId::value).toList())));
    }

    @Override
    public List<PlaceId> findPlaceIdsInList(UserId userId, String listName) {
        return jdbcTemplate.query(
                """
                SELECT DISTINCT place_id
                FROM place_memberships
                WHERE user_id = :userId
                  AND list_name = :listName
                """,
                Map.of("userId", userId.value(), "listName", listName),
                (rs, _) -> new PlaceId(JdbcRowReaders.requiredUuid(rs, "place_id")));
    }

    @Override
    public Optional<ListKind> findStrongestListKind(UserId userId, String listName) {
        String sql =
                """
                SELECT list_kind
                FROM place_memberships
                WHERE user_id = :userId
                  AND list_name = :listName
                ORDER BY %s DESC
                LIMIT 1
                """
                        .formatted(ListKindRankSql.rankOf("list_kind"));
        return jdbcTemplate
                .query(
                        sql,
                        Map.of("userId", userId.value(), "listName", listName),
                        (rs, _) -> ListKind.valueOf(JdbcRowReaders.requiredString(rs, "list_kind")))
                .stream()
                .findFirst();
    }

    @Override
    public int mergeListMemberships(
            UserId userId, String sourceListName, String targetListName, ListKind targetKind) {
        String upsertSql =
                """
                INSERT INTO place_memberships (
                    id, place_id, user_id, list_name, list_kind, note, tags, source_url, saved_at
                )
                SELECT
                    gen_random_uuid(),
                    pm.place_id,
                    pm.user_id,
                    :targetListName,
                    :targetKind,
                    pm.note,
                    pm.tags,
                    pm.source_url,
                    pm.saved_at
                FROM place_memberships pm
                WHERE pm.user_id = :userId
                  AND pm.list_name = :sourceListName
                ON CONFLICT (place_id, list_name) DO UPDATE
                SET list_kind = CASE
                        WHEN %s >= %s THEN place_memberships.list_kind
                        ELSE EXCLUDED.list_kind
                    END,
                    note = COALESCE(place_memberships.note, EXCLUDED.note),
                    tags = COALESCE(place_memberships.tags, EXCLUDED.tags),
                    source_url = COALESCE(place_memberships.source_url, EXCLUDED.source_url),
                    saved_at = COALESCE(place_memberships.saved_at, EXCLUDED.saved_at)
                """
                        .formatted(
                                ListKindRankSql.rankOf("place_memberships.list_kind"),
                                ListKindRankSql.rankOf("EXCLUDED.list_kind"));
        jdbcTemplate.update(
                upsertSql,
                new MapSqlParameterSource()
                        .addValue("userId", userId.value())
                        .addValue("sourceListName", sourceListName)
                        .addValue("targetListName", targetListName)
                        .addValue("targetKind", targetKind.name()));
        return deleteListMemberships(userId, sourceListName);
    }

    @Override
    public int deleteListMemberships(UserId userId, String listName) {
        return jdbcTemplate.update(
                """
                DELETE FROM place_memberships
                WHERE user_id = :userId
                  AND list_name = :listName
                """,
                Map.of("userId", userId.value(), "listName", listName));
    }

    Map<PlaceId, List<StoredMembership>> loadMemberships(List<UUID> placeIds) {
        List<StoredMembership> memberships =
                jdbcTemplate.query(
                        """
                        SELECT
                            place_id,
                            list_name,
                            list_kind,
                            note,
                            tags,
                            source_url,
                            saved_at
                        FROM place_memberships
                        WHERE place_id = ANY(:placeIds)
                        ORDER BY saved_at DESC NULLS LAST, list_name ASC
                        """,
                        new MapSqlParameterSource("placeIds", JdbcRowReaders.uuidArray(placeIds)),
                        (rs, _) ->
                                new StoredMembership(
                                        new PlaceId(JdbcRowReaders.requiredUuid(rs, "place_id")),
                                        JdbcRowReaders.requiredString(rs, "list_name"),
                                        ListKind.valueOf(
                                                JdbcRowReaders.requiredString(rs, "list_kind")),
                                        rs.getString("note"),
                                        rs.getString("tags"),
                                        rs.getString("source_url"),
                                        JdbcRowReaders.nullableInstant(rs, "saved_at")));
        return memberships.stream()
                .collect(
                        Collectors.groupingBy(
                                StoredMembership::placeId, Collectors.toUnmodifiableList()));
    }
}
