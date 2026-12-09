package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListMode;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListRequest;
import com.meanderatlas.atlas.adapter.web.dto.DeleteListResultView;
import com.meanderatlas.atlas.adapter.web.dto.MergeListRequest;
import com.meanderatlas.atlas.adapter.web.dto.MergeListResultView;
import com.meanderatlas.shared.ListKind;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlaceAndListDeletionE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void cleanup() {
        jdbc.update(
                "DELETE FROM list_preferences WHERE user_id IN (:u1, :u2)",
                Map.of("u1", USER_ID, "u2", OTHER_USER_ID));
        jdbc.update(
                "DELETE FROM places WHERE user_id IN (:u1, :u2)",
                Map.of("u1", USER_ID, "u2", OTHER_USER_ID));
    }

    @Test
    void deletesOwnedPlaceAndRejectsUnknownOrForeignPlace() {
        UUID ownedId = insertPlace(USER_ID, "Delete Me", "BACKLOG");
        insertMembership(USER_ID, ownedId, "Temp List", "CUSTOM", "keep note");
        UUID foreignId = insertPlace(OTHER_USER_ID, "Other User Place", "BACKLOG");

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();

        ResponseEntity<Void> deleted =
                client.delete()
                        .uri("/api/v1/atlas/places/{id}", ownedId)
                        .retrieve()
                        .toBodilessEntity();
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(countPlaces(USER_ID)).isZero();

        HttpStatus missingStatus =
                client.delete()
                        .uri("/api/v1/atlas/places/{id}", ownedId)
                        .exchange((_, res) -> HttpStatus.valueOf(res.getStatusCode().value()));
        assertThat(missingStatus).isEqualTo(HttpStatus.NOT_FOUND);

        HttpStatus foreignStatus =
                client.delete()
                        .uri("/api/v1/atlas/places/{id}", foreignId)
                        .exchange((_, res) -> HttpStatus.valueOf(res.getStatusCode().value()));
        assertThat(foreignStatus).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(countPlaces(OTHER_USER_ID)).isEqualTo(1);
    }

    @Test
    void mergesListsPreservingNotesAndRecomputingDerivedRoles() {
        UUID placeA = insertPlace(USER_ID, "Spot A", "MUST_SEE");
        UUID placeB = insertPlace(USER_ID, "Spot B", "BACKLOG");
        insertMembership(USER_ID, placeA, "Starred", "STARRED", "from starred");
        insertMembership(USER_ID, placeB, "Logistics", "CUSTOM", null);
        insertPreference(USER_ID, "Starred", "#214C5A", false);

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();

        ResponseEntity<MergeListResultView> merged =
                client.post()
                        .uri("/api/v1/atlas/lists/merge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new MergeListRequest("Starred", "Logistics", null))
                        .retrieve()
                        .toEntity(MergeListResultView.class);
        assertThat(merged.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(merged.getBody()).isNotNull();
        assertThat(merged.getBody().movedPlaceCount()).isEqualTo(1);
        assertThat(merged.getBody().targetListKind()).isEqualTo(ListKind.CUSTOM);
        assertThat(derivedRoleOf(placeA)).isEqualTo("BACKLOG");
        assertThat(countMemberships(USER_ID, "Starred")).isZero();
        assertThat(countMemberships(USER_ID, "Logistics")).isEqualTo(2);
        assertThat(countPreferences(USER_ID, "Starred")).isZero();

        HttpStatus sameNameStatus =
                client.post()
                        .uri("/api/v1/atlas/lists/merge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new MergeListRequest("Logistics", "Logistics", null))
                        .exchange((_, res) -> HttpStatus.valueOf(res.getStatusCode().value()));
        assertThat(sameNameStatus).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void deletesWholeListWithRemoveOnlyAndDeletePlacesModes() {
        UUID keepPlace = insertPlace(USER_ID, "Keep Spot", "MUST_SEE");
        insertMembership(USER_ID, keepPlace, "Unlist Me", "STARRED", null);
        insertPreference(USER_ID, "Unlist Me", "#8C3B5A", true);

        UUID doomedA = insertPlace(USER_ID, "Doomed A", "BACKLOG");
        UUID doomedB = insertPlace(USER_ID, "Doomed B", "BACKLOG");
        insertMembership(USER_ID, doomedA, "Noise List", "CUSTOM", null);
        insertMembership(USER_ID, doomedB, "Noise List", "CUSTOM", null);
        insertPreference(USER_ID, "Noise List", "#3D6B4F", false);

        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();

        ResponseEntity<DeleteListResultView> unlisted =
                client.post()
                        .uri("/api/v1/atlas/lists/delete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new DeleteListRequest("Unlist Me", DeleteListMode.REMOVE_LIST_ONLY))
                        .retrieve()
                        .toEntity(DeleteListResultView.class);
        assertThat(unlisted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(unlisted.getBody()).isNotNull();
        assertThat(unlisted.getBody().removedMembershipCount()).isEqualTo(1);
        assertThat(unlisted.getBody().deletedPlaceCount()).isZero();
        assertThat(countPlaces(USER_ID)).isEqualTo(3);
        assertThat(derivedRoleOf(keepPlace)).isEqualTo("BACKLOG");
        assertThat(countPreferences(USER_ID, "Unlist Me")).isZero();

        ResponseEntity<DeleteListResultView> deleted =
                client.post()
                        .uri("/api/v1/atlas/lists/delete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new DeleteListRequest("Noise List", DeleteListMode.DELETE_PLACES))
                        .retrieve()
                        .toEntity(DeleteListResultView.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deleted.getBody()).isNotNull();
        assertThat(deleted.getBody().deletedPlaceCount()).isEqualTo(2);
        assertThat(countPlaces(USER_ID)).isEqualTo(1);
        assertThat(countPreferences(USER_ID, "Noise List")).isZero();
    }

    private UUID insertPlace(UUID userId, String name, String derivedRole) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(19.9354, 50.0540), 4326),
                     'TAKEOUT', 'LANDMARK', 'HEURISTIC', :role)
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", userId)
                        .addValue("name", name)
                        .addValue("role", derivedRole));
        return id;
    }

    private void insertMembership(
            UUID userId, UUID placeId, String listName, String listKind, @Nullable String note) {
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
                        .addValue("userId", userId)
                        .addValue("listName", listName)
                        .addValue("listKind", listKind)
                        .addValue("note", note));
    }

    private void insertPreference(UUID userId, String listName, String colorHex, boolean hidden) {
        jdbc.update(
                """
                INSERT INTO list_preferences (user_id, list_name, color_hex, hidden)
                VALUES (:userId, :listName, :colorHex, :hidden)
                """,
                Map.of(
                        "userId", userId,
                        "listName", listName,
                        "colorHex", colorHex,
                        "hidden", hidden));
    }

    private long countPlaces(UUID userId) {
        Long count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM places WHERE user_id = :userId",
                        Map.of("userId", userId),
                        Long.class);
        return count == null ? 0L : count;
    }

    private long countMemberships(UUID userId, String listName) {
        Long count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM place_memberships WHERE user_id = :userId AND list_name = :listName",
                        Map.of("userId", userId, "listName", listName),
                        Long.class);
        return count == null ? 0L : count;
    }

    private long countPreferences(UUID userId, String listName) {
        Long count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM list_preferences WHERE user_id = :userId AND list_name = :listName",
                        Map.of("userId", userId, "listName", listName),
                        Long.class);
        return count == null ? 0L : count;
    }

    private String derivedRoleOf(UUID placeId) {
        String role =
                jdbc.queryForObject(
                        "SELECT derived_role FROM places WHERE id = :id",
                        Map.of("id", placeId),
                        String.class);
        return role == null ? "" : role;
    }
}
