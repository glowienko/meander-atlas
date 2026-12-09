package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.adapter.web.dto.ListFacetView;
import com.meanderatlas.atlas.adapter.web.dto.ListPreferenceRequest;
import com.meanderatlas.atlas.adapter.web.dto.ListPreferenceView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ListPreferencesE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String LIST = "Prefs Starred";
    private static final String OTHER_LIST = "Prefs Backup";
    private static final String SLATE_TEAL = "#214C5A";
    private static final String PREFERENCES_PATH = "/api/v1/atlas/lists/preferences";

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    void resetTestRows() {
        cleanupTestRows();
    }

    @AfterEach
    void cleanupTestRows() {
        jdbc.update(
                "DELETE FROM list_preferences WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
    }

    @Test
    void persistsColorAndHiddenFlagsOnUserLevelListFacets() {
        seedSavedPlace(LIST, "STARRED");
        seedSavedPlace(OTHER_LIST, "CUSTOM");
        RestClient client = client();
        assertFacet(client, LIST, null, false);
        assertThat(client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class))
                .isNotNull()
                .satisfies(stats -> assertThat(stats.lists()).hasSize(2));

        ListPreferenceView colored =
                client.put()
                        .uri(PREFERENCES_PATH)
                        .body(new ListPreferenceRequest(LIST, SLATE_TEAL, false))
                        .retrieve()
                        .body(ListPreferenceView.class);
        assertThat(colored).isNotNull();
        assertThat(colored.listName()).isEqualTo(LIST);
        assertThat(colored.colorHex()).isEqualTo(SLATE_TEAL);
        assertThat(colored.hidden()).isFalse();
        assertFacet(client, LIST, SLATE_TEAL, false);
        assertFacet(client, OTHER_LIST, null, false);

        ListPreferenceView hidden =
                client.put()
                        .uri(PREFERENCES_PATH)
                        .body(new ListPreferenceRequest(LIST, "   ", true))
                        .retrieve()
                        .body(ListPreferenceView.class);
        assertThat(hidden).isNotNull();
        assertThat(hidden.colorHex()).isNull();
        assertThat(hidden.hidden()).isTrue();
        assertFacet(client, LIST, null, true);

        client.put()
                .uri(PREFERENCES_PATH)
                .body(new ListPreferenceRequest(LIST, SLATE_TEAL, false))
                .retrieve()
                .toBodilessEntity();
        assertFacet(client, LIST, SLATE_TEAL, false);
        assertThat(
                        jdbc.query(
                                """
                                SELECT list_name, color_hex, hidden
                                FROM list_preferences
                                WHERE user_id = :userId
                                ORDER BY list_name
                                """,
                                Map.of("userId", USER_ID),
                                (rs, _) ->
                                        tuple(
                                                rs.getString("list_name"),
                                                rs.getString("color_hex"),
                                                rs.getBoolean("hidden"))))
                .containsExactly(tuple(LIST, SLATE_TEAL, false));
    }

    @Test
    void rejectsInvalidColorsWithBadRequestAndDatabaseCheck() {
        seedSavedPlace(LIST, "STARRED");
        RestClient client = client();

        for (String invalidColor : List.of("#12345", "teal", "#GGGGGG")) {
            assertThatThrownBy(() ->
                            client.put()
                                    .uri(PREFERENCES_PATH)
                                    .body(new ListPreferenceRequest(LIST, invalidColor, false))
                                    .retrieve()
                                    .toBodilessEntity())
                    .isInstanceOf(HttpClientErrorException.BadRequest.class);
        }

        assertThatThrownBy(() ->
                        client.put()
                                .uri(PREFERENCES_PATH)
                                .body(new ListPreferenceRequest("   ", SLATE_TEAL, false))
                                .retrieve()
                                .toBodilessEntity())
                .isInstanceOf(HttpClientErrorException.BadRequest.class);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO list_preferences
                                    (user_id, list_name, color_hex)
                                VALUES
                                    (:userId, :list, '#12345')
                                """,
                                Map.of("userId", USER_ID, "list", LIST)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void migratesThePerUserPerListPreferenceTable() {
        List<@Nullable String> columns =
                jdbc.queryForList(
                        """
                        SELECT column_name
                        FROM information_schema.columns
                        WHERE table_schema = 'public'
                          AND table_name = 'list_preferences'
                        """,
                        Map.of(),
                        String.class);

        assertThat(columns)
                .containsExactlyInAnyOrder(
                        "user_id", "list_name", "color_hex", "hidden", "updated_at");

        List<@Nullable String> primaryKeyColumns =
                jdbc.queryForList(
                        """
                        SELECT kcu.column_name
                        FROM information_schema.table_constraints tc
                        JOIN information_schema.key_column_usage kcu
                          ON kcu.constraint_name = tc.constraint_name
                         AND kcu.table_schema = tc.table_schema
                        WHERE tc.constraint_type = 'PRIMARY KEY'
                          AND tc.table_schema = 'public'
                          AND tc.table_name = 'list_preferences'
                        ORDER BY kcu.ordinal_position
                        """,
                        Map.of(),
                        String.class);

        assertThat(primaryKeyColumns).containsExactly("user_id", "list_name");
    }

    private RestClient client() {
        return RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
    }

    private void assertFacet(
            RestClient client,
            String listName,
            @Nullable String expectedColor,
            boolean expectedHidden) {
        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);
        assertThat(stats).isNotNull();
        ListFacetView facet =
                stats.lists().stream()
                        .filter(item -> item.listName().equals(listName))
                        .findFirst()
                        .orElseThrow();
        assertThat(facet.colorHex()).isEqualTo(expectedColor);
        assertThat(facet.hidden()).isEqualTo(expectedHidden);
    }

    private void seedSavedPlace(String listName, String listKind) {
        UUID placeId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role
                )
                VALUES (
                    :id, :userId, :name,
                    ST_SetSRID(ST_MakePoint(19.9354, 50.0540), 4326),
                    'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'MUST_SEE'
                )
                """,
                new MapSqlParameterSource()
                        .addValue("id", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("name", "Preference Test " + listName));
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind)
                VALUES
                    (:id, :placeId, :userId, :list, :kind)
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("placeId", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("list", listName)
                        .addValue("kind", listKind));
    }
}
