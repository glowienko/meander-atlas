package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.ingestion.domain.takeout.CanonicalListName;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class CanonicalizeListNamesMigrationTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLACE_A = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID PLACE_B = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID PLACE_C = UUID.fromString("33333333-3333-4333-8333-333333333333");

    private static final Instant SAVED_AT = Instant.parse("2026-02-01T00:00:00Z");

    private static final List<String> LEGACY_NAMES =
            List.of(
                    "Want to go",
                    "Saved places",
                    "Saved places (2)",
                    "Starred places",
                    "Zapisane miejsca",
                    "Google Reviews",
                    "Ulubione",
                    "Favorite places");

    private static NamedParameterJdbcTemplate jdbc;

    @BeforeAll
    static void migratesLegacyListNamesInBothTables() {
        String schema = "mig_canonicalize_lists";
        DataSource dataSource = PostgisContainer.schemaDataSource(schema);
        jdbc = new NamedParameterJdbcTemplate(dataSource);
        PostgisContainer.migrateSchema(dataSource, schema, "14");
        insertPlace(PLACE_A, "Migration Place A");
        insertPlace(PLACE_B, "Migration Place B");
        insertPlace(PLACE_C, "Migration Place C");
        insertMembership(
                PLACE_A, "Want to go", "WANT_TO_GO", "note from the English file", null, null);
        insertMembership(PLACE_A, "Chcę odwiedzić", "WANT_TO_GO", null, null, null);
        insertMembership(PLACE_A, "Google Reviews", "REVIEW", "loved the courtyard", null, null);
        insertMembership(PLACE_B, "Saved places (2)", "STARRED", null, null, null);
        insertMembership(PLACE_B, "Zapisane miejsca", "CUSTOM", null, "bucket-list", SAVED_AT);
        insertMembership(PLACE_C, "Wazne miejsca", "STARRED", null, null, null);
        insertMembership(PLACE_C, "Miejsca oznaczone gwiazdką", "STARRED", null, null, null);
        insertPreference("Want to go", "#AA3344", true);
        insertPreference("Chcę odwiedzić", null, false);
        insertPreference("Saved places (2)", null, false);
        PostgisContainer.migrateSchema(dataSource, schema, "latest");
    }

    @Test
    void collapsesWantToGoDuplicatesOntoTheCanonicalListAndKeepsTheNote() {
        assertThat(listNames(PLACE_A))
                .containsExactlyInAnyOrder(CanonicalListName.WANT_TO_GO, CanonicalListName.REVIEWS);

        assertThat(listKind(PLACE_A, CanonicalListName.WANT_TO_GO)).isEqualTo("WANT_TO_GO");
        assertThat(listKind(PLACE_A, CanonicalListName.REVIEWS)).isEqualTo("REVIEW");
        assertThat(note(PLACE_A, CanonicalListName.WANT_TO_GO))
                .isEqualTo("note from the English file");
    }

    @Test
    void keepsTheStrongestKindAndFillsMissingMetadataFromTheMergedRow() {
        assertThat(listNames(PLACE_B)).containsExactly(CanonicalListName.IMPORTANT_PLACES);
        assertThat(listKind(PLACE_B, CanonicalListName.IMPORTANT_PLACES)).isEqualTo("STARRED");
        assertThat(tags(PLACE_B, CanonicalListName.IMPORTANT_PLACES)).isEqualTo("bucket-list");
        assertThat(savedAt(PLACE_B, CanonicalListName.IMPORTANT_PLACES))
                .isEqualTo(Timestamp.from(SAVED_AT));
    }

    @Test
    void foldsAccentedAndUnaccentedSpellingsIntoOneRow() {
        assertThat(listNames(PLACE_C)).containsExactly(CanonicalListName.IMPORTANT_PLACES);
    }

    @Test
    void removesEveryLegacyListNameFromMemberships() {
        Integer legacyMemberships =
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)::int
                        FROM place_memberships
                        WHERE list_name IN (:legacyNames)
                        """,
                        Map.of("legacyNames", LEGACY_NAMES),
                        Integer.class);
        assertThat(legacyMemberships).isZero();
    }

    @Test
    void keepsTheColoredPreferenceEvenWhenItIsTheHiddenOne() {
        List<Map<String, @Nullable Object>> wantToGoPreferences =
                jdbc.queryForList(
                        """
                        SELECT list_name, color_hex, hidden
                        FROM list_preferences
                        WHERE user_id = :userId
                          AND list_name = :listName
                        """,
                        Map.of("userId", USER_ID, "listName", CanonicalListName.WANT_TO_GO));
        assertThat(wantToGoPreferences).hasSize(1);
        assertThat(wantToGoPreferences.getFirst().get("color_hex")).isEqualTo("#AA3344");
        assertThat(wantToGoPreferences.getFirst().get("hidden")).isEqualTo(true);

        List<@Nullable String> preferenceNames =
                jdbc.queryForList(
                        "SELECT list_name FROM list_preferences WHERE user_id = :userId ORDER BY list_name",
                        Map.of("userId", USER_ID),
                        String.class);
        assertThat(preferenceNames)
                .containsExactlyInAnyOrder(
                        CanonicalListName.IMPORTANT_PLACES, CanonicalListName.WANT_TO_GO);
    }

    private static List<@Nullable String> listNames(UUID placeId) {
        return jdbc.queryForList(
                "SELECT list_name FROM place_memberships WHERE place_id = :placeId ORDER BY list_name",
                Map.of("placeId", placeId),
                String.class);
    }

    private static @Nullable String listKind(UUID placeId, String listName) {
        return jdbc.queryForObject(
                """
                SELECT list_kind
                FROM place_memberships
                WHERE place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of("placeId", placeId, "listName", listName),
                String.class);
    }

    private static @Nullable String note(UUID placeId, String listName) {
        return jdbc.queryForObject(
                """
                SELECT note
                FROM place_memberships
                WHERE place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of("placeId", placeId, "listName", listName),
                String.class);
    }

    private static @Nullable String tags(UUID placeId, String listName) {
        return jdbc.queryForObject(
                """
                SELECT tags
                FROM place_memberships
                WHERE place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of("placeId", placeId, "listName", listName),
                String.class);
    }

    private static @Nullable Object savedAt(UUID placeId, String listName) {
        return jdbc.queryForObject(
                """
                SELECT saved_at
                FROM place_memberships
                WHERE place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of("placeId", placeId, "listName", listName),
                Object.class);
    }

    private static void insertPlace(UUID id, String name) {
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(19.9354, 50.0540), 4326),
                     'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'BACKLOG')
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name));
    }

    private static void insertMembership(
            UUID placeId,
            String listName,
            String listKind,
            @Nullable String note,
            @Nullable String tags,
            @Nullable Instant savedAt) {
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind, note, tags, saved_at)
                VALUES
                    (:id, :placeId, :userId, :listName, :listKind, :note, :tags, :savedAt)
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("placeId", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("listName", listName)
                        .addValue("listKind", listKind)
                        .addValue("note", note)
                        .addValue("tags", tags)
                        .addValue("savedAt", savedAt == null ? null : Timestamp.from(savedAt)));
    }

    private static void insertPreference(
            String listName, @Nullable String colorHex, boolean hidden) {
        jdbc.update(
                """
                INSERT INTO list_preferences (user_id, list_name, color_hex, hidden)
                VALUES (:userId, :listName, :colorHex, :hidden)
                """,
                new MapSqlParameterSource()
                        .addValue("userId", USER_ID)
                        .addValue("listName", listName)
                        .addValue("colorHex", colorHex)
                        .addValue("hidden", hidden));
    }
}
