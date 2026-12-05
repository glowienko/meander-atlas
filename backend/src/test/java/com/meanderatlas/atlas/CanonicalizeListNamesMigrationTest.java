package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.ingestion.domain.takeout.CanonicalListName;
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

    private static final List<String> LEGACY_NAMES =
            List.of(
                    "Want to go",
                    "Saved places",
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
        insertMembership(PLACE_A, "Want to go", "WANT_TO_GO", "note from the English file");
        insertMembership(PLACE_A, "Chcę odwiedzić", "WANT_TO_GO", null);
        insertMembership(PLACE_A, "Google Reviews", "REVIEW", "loved the courtyard");
        insertMembership(PLACE_B, "Saved places", "STARRED", null);
        insertMembership(PLACE_B, "Zapisane miejsca", "STARRED", "kept from the Polish file");
        insertPreference("Want to go", "#AA3344", false);
        insertPreference("Chcę odwiedzić", null, true);
        PostgisContainer.migrateSchema(dataSource, schema, "latest");
    }

    @Test
    void collapsesWantToGoDuplicatesOntoTheCanonicalListAndKeepsTheNote() {
        assertThat(listNames(PLACE_A))
                .containsExactlyInAnyOrder(CanonicalListName.WANT_TO_GO, CanonicalListName.REVIEWS);

        String note =
                jdbc.queryForObject(
                        """
                        SELECT note
                        FROM place_memberships
                        WHERE user_id = :userId
                          AND place_id = :placeId
                          AND list_name = :listName
                        """,
                        Map.of(
                                "userId", USER_ID,
                                "placeId", PLACE_A,
                                "listName", CanonicalListName.WANT_TO_GO),
                        String.class);
        assertThat(note).isEqualTo("note from the English file");
        assertThat(listKind(PLACE_A, CanonicalListName.REVIEWS)).isEqualTo("REVIEW");
    }

    @Test
    void collapsesStarredDuplicatesOntoImportantPlaces() {
        assertThat(listNames(PLACE_B)).containsExactly(CanonicalListName.IMPORTANT_PLACES);
        assertThat(listKind(PLACE_B, CanonicalListName.IMPORTANT_PLACES)).isEqualTo("STARRED");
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
    void keepsTheColoredPreferenceWhenCollidingPreferencesMerge() {
        List<Map<String, @Nullable Object>> preferences =
                jdbc.queryForList(
                        "SELECT list_name, color_hex, hidden FROM list_preferences WHERE user_id = :userId",
                        Map.of("userId", USER_ID));
        assertThat(preferences).hasSize(1);
        assertThat(preferences.getFirst().get("list_name")).isEqualTo(CanonicalListName.WANT_TO_GO);
        assertThat(preferences.getFirst().get("color_hex")).isEqualTo("#AA3344");
        assertThat(preferences.getFirst().get("hidden")).isEqualTo(false);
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
            UUID placeId, String listName, String listKind, @Nullable String note) {
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind, note)
                VALUES
                    (:id, :placeId, :userId, :listName, :listKind, :note)
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("placeId", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("listName", listName)
                        .addValue("listKind", listKind)
                        .addValue("note", note));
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
