package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.TestEnvironment;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Tag("e2e")
@Testcontainers
class UnifyListsPerUserMigrationTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLACE_ID = UUID.fromString("4d0f8c22-91b8-4a1e-9ff5-6f53e5b3a111");
    private static final UUID TIE_HIGH_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID TIE_LOW_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID NULL_SAVED_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TIMESTAMPED_ID =
            UUID.fromString("99999999-9999-9999-9999-999999999999");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(
                    DockerImageName.parse(TestEnvironment.POSTGIS_IMAGE)
                            .asCompatibleSubstituteFor(TestEnvironment.POSTGRES_COMPATIBLE_IMAGE));

    @Test
    void dedupesLegacyMembershipsAndPreferencesOntoUserLevelKeys() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        NamedParameterJdbcTemplate jdbc = new NamedParameterJdbcTemplate(dataSource);
        migrate(dataSource, "11");
        seedLegacyRows(jdbc);

        migrate(dataSource, "latest");

        assertThat(listKinds(jdbc))
                .containsExactlyInAnyOrder(
                        Map.entry("Tie Break", "CUSTOM"),
                        Map.entry("Nulls Last", "CUSTOM"),
                        Map.entry("Want to go", "STARRED"),
                        Map.entry("Starred", "FAVORITE"));
        assertThat(
                        jdbc.queryForObject(
                                """
                                SELECT note
                                FROM place_memberships
                                WHERE place_id = :placeId
                                  AND list_name = 'Starred'
                                """,
                                Map.of("placeId", PLACE_ID),
                                String.class))
                .isEqualTo("newest saved");
        assertThat(
                        jdbc.queryForObject(
                                """
                                SELECT note
                                FROM place_memberships
                                WHERE place_id = :placeId
                                  AND list_name = 'Tie Break'
                                """,
                                Map.of("placeId", PLACE_ID),
                                String.class))
                .isEqualTo("lowest id");
        assertThat(
                        jdbc.queryForObject(
                                """
                                SELECT note
                                FROM place_memberships
                                WHERE place_id = :placeId
                                  AND list_name = 'Nulls Last'
                                """,
                                Map.of("placeId", PLACE_ID),
                                String.class))
                .isEqualTo("timestamped saved");
        assertThat(preferenceColor(jdbc)).isEqualTo("#333333");
        assertThat(importAccount(jdbc)).isEqualTo("legacy-account");

        List<@Nullable String> membershipColumns =
                jdbc.queryForList(
                        """
                        SELECT column_name
                        FROM information_schema.columns
                        WHERE table_schema = 'public'
                          AND table_name = 'place_memberships'
                        """,
                        Map.of(),
                        String.class);
        assertThat(membershipColumns).doesNotContain("account_label");

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO place_memberships
                                    (id, place_id, user_id, list_name, list_kind)
                                VALUES
                                    (:id, :placeId, :userId, 'Want to go', 'CUSTOM')
                                """,
                                Map.of(
                                        "id", UUID.randomUUID(),
                                        "placeId", PLACE_ID,
                                        "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static void seedLegacyRows(NamedParameterJdbcTemplate jdbc) {
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source,
                    category, category_source, derived_role
                )
                VALUES (
                    :id, :userId, 'Migration Castle',
                    ST_SetSRID(ST_MakePoint(19.9354, 50.0540), 4326),
                    'TAKEOUT', 'LANDMARK', 'HEURISTIC', 'MUST_SEE'
                )
                """,
                Map.of("id", PLACE_ID, "userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, account_label, list_name, list_kind, note, saved_at)
                VALUES
                    (:customId, :placeId, :userId, 'a', 'Want to go', 'CUSTOM', 'weaker kind',
                     '2026-02-01T00:00:00Z'),
                    (:starredId, :placeId, :userId, 'b', 'Want to go', 'STARRED', 'strongest kind',
                     '2025-01-01T00:00:00Z'),
                    (:wantedId, :placeId, :userId, 'c', 'Want to go', 'WANT_TO_GO', 'middle kind',
                     '2026-03-01T00:00:00Z'),
                    (:olderSavedId, :placeId, :userId, 'a', 'Starred', 'FAVORITE', 'older saved',
                     '2025-01-01T00:00:00Z'),
                    (:newerSavedId, :placeId, :userId, 'b', 'Starred', 'FAVORITE', 'newest saved',
                     '2026-01-01T00:00:00Z'),
                    (:highTieId, :placeId, :userId, 'a', 'Tie Break', 'CUSTOM', 'highest id',
                     '2026-01-01T00:00:00Z'),
                    (:lowTieId, :placeId, :userId, 'b', 'Tie Break', 'CUSTOM', 'lowest id',
                     '2026-01-01T00:00:00Z'),
                    (:nullSavedId, :placeId, :userId, 'a', 'Nulls Last', 'CUSTOM', 'null saved',
                     NULL),
                    (:timestampedId, :placeId, :userId, 'b', 'Nulls Last', 'CUSTOM',
                     'timestamped saved', '2026-01-01T00:00:00Z')
                """,
                new MapSqlParameterSource()
                        .addValue("customId", UUID.randomUUID())
                        .addValue("starredId", UUID.randomUUID())
                        .addValue("wantedId", UUID.randomUUID())
                        .addValue("olderSavedId", UUID.randomUUID())
                        .addValue("newerSavedId", UUID.randomUUID())
                        .addValue("highTieId", TIE_HIGH_ID)
                        .addValue("lowTieId", TIE_LOW_ID)
                        .addValue("nullSavedId", NULL_SAVED_ID)
                        .addValue("timestampedId", TIMESTAMPED_ID)
                        .addValue("placeId", PLACE_ID)
                        .addValue("userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO list_preferences
                    (user_id, account_label, list_name, color_hex, hidden, updated_at)
                VALUES
                    (:userId, 'a', 'Want to go', '#111111', FALSE, '2026-01-01T00:00:00Z'),
                    (:userId, 'b', 'Want to go', '#222222', TRUE, '2026-02-01T00:00:00Z'),
                    (:userId, 'c', 'Want to go', '#333333', FALSE, '2026-02-01T00:00:00Z')
                """,
                Map.of("userId", USER_ID));

        UUID batchId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO import_batches
                    (id, user_id, account_label, content_sha256, source_type, status, record_count)
                VALUES
                    (:id, :userId, 'legacy-account', 'legacy-sha', 'LOCAL_DIRECTORY', 'COMPLETED', 1)
                """,
                Map.of("id", batchId, "userId", USER_ID));
        jdbc.update(
                """
                INSERT INTO import_records
                    (id, batch_id, user_id, account_label, record_type, source_file, payload_json)
                VALUES
                    (:id, :batchId, :userId, 'legacy-account', 'SAVED_CSV', 'Want to go.csv', '{}')
                """,
                Map.of("id", UUID.randomUUID(), "batchId", batchId, "userId", USER_ID));
    }

    private static List<Map.Entry<String, String>> listKinds(NamedParameterJdbcTemplate jdbc) {
        return jdbc.query(
                "SELECT list_name, list_kind FROM place_memberships WHERE user_id = :userId",
                Map.of("userId", USER_ID),
                (rs, _) -> Map.entry(rs.getString("list_name"), rs.getString("list_kind")));
    }

    private static String preferenceColor(NamedParameterJdbcTemplate jdbc) {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        """
                        SELECT color_hex
                        FROM list_preferences
                        WHERE user_id = :userId
                          AND list_name = 'Want to go'
                        """,
                        Map.of("userId", USER_ID),
                        String.class));
    }

    private static String importAccount(NamedParameterJdbcTemplate jdbc) {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        """
                        SELECT google_account
                        FROM import_batches
                        WHERE user_id = :userId
                        """,
                        Map.of("userId", USER_ID),
                        String.class));
    }

    private static void migrate(DriverManagerDataSource dataSource, String target) {
        Flyway.configure().dataSource(dataSource).target(target).load().migrate();
    }
}
