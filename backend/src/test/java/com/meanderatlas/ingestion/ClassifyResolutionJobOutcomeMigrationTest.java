package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.TestEnvironment;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Tag("e2e")
@Testcontainers
class ClassifyResolutionJobOutcomeMigrationTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(
                    DockerImageName.parse(TestEnvironment.POSTGIS_IMAGE)
                            .asCompatibleSubstituteFor(TestEnvironment.POSTGRES_COMPATIBLE_IMAGE));

    private static NamedParameterJdbcTemplate jdbc;

    @BeforeAll
    static void backfillLegacySkipsThroughTheOutcomeMigration() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new NamedParameterJdbcTemplate(dataSource);
        migrate(dataSource, "7");
        insertSkippedJob("overpass: 429 Too Many Requests");
        insertSkippedJob("photon-global: provider returned 504");
        insertSkippedJob("photon-anchored: provider returned 408");
        insertSkippedJob("Overpass remark indicates error: runtime error: Query timed out");
        insertSkippedJob("No confident match in Overpass");
        insertSkippedJob("Placeholder title cannot be geocoded");
        migrate(dataSource, "latest");
    }

    @Test
    void classifiesTransientProviderFailuresAsRetryableTransportFailures() {
        List<Map.Entry<String, String>> classified =
                jdbc.query(
                        "SELECT last_error, outcome FROM resolution_jobs",
                        (rs, _) -> Map.entry(rs.getString("last_error"), rs.getString("outcome")));

        assertThat(classified)
                .containsExactlyInAnyOrder(
                        Map.entry("overpass: 429 Too Many Requests", "TRANSPORT_FAILURE"),
                        Map.entry("photon-global: provider returned 504", "TRANSPORT_FAILURE"),
                        Map.entry("photon-anchored: provider returned 408", "TRANSPORT_FAILURE"),
                        Map.entry(
                                "Overpass remark indicates error: runtime error: Query timed out",
                                "TRANSPORT_FAILURE"),
                        Map.entry("No confident match in Overpass", "NO_MATCH"),
                        Map.entry("Placeholder title cannot be geocoded", "INVALID_INPUT"));
    }

    private static void migrate(DriverManagerDataSource dataSource, String target) {
        Flyway.configure().dataSource(dataSource).target(target).load().migrate();
    }

    private static void insertSkippedJob(String lastError) {
        jdbc.update(
                """
                INSERT INTO resolution_jobs (
                    id, user_id, place_id, job_type, status, attempts, last_error
                )
                VALUES (:id, :userId, NULL, 'OPEN_CATALOG_ENRICH', 'SKIPPED', 3, :lastError)
                """,
                new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("userId", USER_ID)
                        .addValue("lastError", lastError, Types.VARCHAR));
    }
}
