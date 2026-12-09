package com.meanderatlas;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.containers.Container.ExecResult;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SchemaExportE2eTest implements PostgisContainer {

    private static final String SYNC_SCHEMA_PROPERTY = "meanderatlas.syncSchema";
    private static final String DEFAULT_SYNC_SCHEMA = "true";

    @Test
    void exportsDeterministicPublicSchema() throws IOException, InterruptedException {
        if (!Boolean.parseBoolean(System.getProperty(SYNC_SCHEMA_PROPERTY, DEFAULT_SYNC_SCHEMA))) {
            return;
        }

        ExecResult result =
                POSTGIS.execInContainer(
                        "pg_dump",
                        "--schema-only",
                        "--no-owner",
                        "--no-privileges",
                        "--schema=public",
                        "--exclude-table=public.flyway_schema_history",
                        "--exclude-table=public.spatial_ref_sys",
                        "--exclude-table=public.geography_columns",
                        "--exclude-table=public.geometry_columns",
                        "--username=" + POSTGIS.getUsername(),
                        "--dbname=" + POSTGIS.getDatabaseName());
        assertThat(result.getExitCode()).as(result.getStderr()).isZero();

        String schema = normalize(result.getStdout());
        assertThat(schema).contains("CREATE TABLE public.places (");
        assertThat(schema).contains("CREATE TABLE public.cities (");
        assertThat(schema).doesNotContain("flyway_schema_history", "spatial_ref_sys");
        assertThat(schema).doesNotContain("geography_columns", "geometry_columns");

        Path outputPath =
                Path.of(TestEnvironment.CONTRACTS_SCHEMA_PATH).toAbsolutePath().normalize();
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, schema, StandardCharsets.UTF_8);
    }

    private static String normalize(String rawSchema) {
        return Arrays.stream(rawSchema.split(";(?:\\R|$)"))
                .map(SchemaExportE2eTest::normalizeStatement)
                .filter(SchemaExportE2eTest::isApplicationDdl)
                .sorted(
                        Comparator.comparingInt(SchemaExportE2eTest::statementGroup)
                                .thenComparing(statement -> statement))
                .map(statement -> statement + ";")
                .collect(joining("\n", "", "\n"));
    }

    private static String normalizeStatement(String statement) {
        String normalized =
                statement
                        .lines()
                        .map(String::strip)
                        .filter(line -> !line.isBlank())
                        .filter(line -> !line.startsWith("--"))
                        .collect(joining("\n"));
        return normalized.startsWith("ALTER TABLE ONLY public.")
                ? normalized.replace('\n', ' ')
                : normalized;
    }

    private static boolean isApplicationDdl(String statement) {
        return statement.startsWith("CREATE TABLE public.")
                || (statement.startsWith("ALTER TABLE ONLY public.")
                        && statement.contains(" ADD CONSTRAINT "))
                || statement.startsWith("CREATE INDEX ")
                || statement.startsWith("CREATE UNIQUE INDEX ");
    }

    private static int statementGroup(String statement) {
        if (statement.startsWith("CREATE TABLE public.")) {
            return 0;
        }
        if (statement.startsWith("ALTER TABLE ONLY public.")) {
            return 1;
        }
        return 2;
    }
}
