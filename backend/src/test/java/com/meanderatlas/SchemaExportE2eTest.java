package com.meanderatlas;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.testcontainers.containers.Container.ExecResult;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SchemaExportE2eTest implements PostgisContainer {

    private static final String CREATE_EXTENSION_PREFIX = "CREATE EXTENSION ";
    private static final String CREATE_TABLE_PREFIX = "CREATE TABLE public.";
    private static final String ALTER_TABLE_PREFIX = "ALTER TABLE ONLY public.";
    private static final String CREATE_INDEX_PREFIX = "CREATE INDEX ";
    private static final String CREATE_UNIQUE_INDEX_PREFIX = "CREATE UNIQUE INDEX ";
    private static final String CREATE_FUNCTION_PREFIX = "CREATE FUNCTION public.";
    private static final String CREATE_TRIGGER_PREFIX = "CREATE TRIGGER ";
    private static final List<String> SIMPLE_DDL_PREFIXES =
            List.of(
                    CREATE_EXTENSION_PREFIX,
                    CREATE_TABLE_PREFIX,
                    CREATE_INDEX_PREFIX,
                    CREATE_UNIQUE_INDEX_PREFIX,
                    CREATE_FUNCTION_PREFIX,
                    CREATE_TRIGGER_PREFIX);

    private static final String EXTENSION_QUERY =
            "SELECT e.extname FROM pg_extension e "
                    + "JOIN pg_namespace n ON n.oid = e.extnamespace "
                    + "WHERE n.nspname = 'public' AND e.extname <> 'plpgsql' "
                    + "ORDER BY e.extname";

    @Test
    void exportsDeterministicPublicSchema() throws IOException, InterruptedException {
        ExecResult extensionResult =
                POSTGIS.execInContainer(
                        "psql",
                        "--tuples-only",
                        "--no-align",
                        "--username=" + POSTGIS.getUsername(),
                        "--dbname=" + POSTGIS.getDatabaseName(),
                        "-c",
                        EXTENSION_QUERY);
        assertThat(extensionResult.getExitCode()).as(extensionResult.getStderr()).isZero();

        ExecResult dumpResult =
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
        assertThat(dumpResult.getExitCode()).as(dumpResult.getStderr()).isZero();

        String schema = normalize(extensionResult.getStdout(), dumpResult.getStdout());
        assertThat(schema).contains("CREATE EXTENSION IF NOT EXISTS pg_trgm;");
        assertThat(schema).contains("CREATE EXTENSION IF NOT EXISTS postgis;");
        assertThat(schema).contains("CREATE TABLE public.places (");
        assertThat(schema).contains("CREATE TABLE public.cities (");
        assertThat(schema).contains("CREATE FUNCTION public.compute_region_focus_bbox()");
        assertThat(schema).contains("CREATE TRIGGER trg_region_boundaries_focus_bbox");
        assertThat(schema).doesNotContain("flyway_schema_history", "spatial_ref_sys");
        assertThat(schema).doesNotContain("geography_columns", "geometry_columns");

        Path outputPath =
                Path.of(TestEnvironment.CONTRACTS_SCHEMA_PATH).toAbsolutePath().normalize();
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, schema, StandardCharsets.UTF_8);
    }

    private static String normalize(String rawExtensions, String rawSchema) {
        Stream<String> extensions =
                rawExtensions
                        .lines()
                        .map(String::strip)
                        .filter(name -> !name.isEmpty())
                        .map(name -> "CREATE EXTENSION IF NOT EXISTS " + name);
        Stream<String> ddlStatements =
                splitSqlStatements(rawSchema).stream()
                        .map(SchemaExportE2eTest::normalizeStatement)
                        .filter(SchemaExportE2eTest::isApplicationDdl);
        return Stream.concat(extensions, ddlStatements)
                .sorted(
                        Comparator.comparingInt(SchemaExportE2eTest::statementGroup)
                                .thenComparing(statement -> statement))
                .map(statement -> statement + ";")
                .collect(joining("\n", "", "\n"));
    }

    private static List<String> splitSqlStatements(String rawSql) {
        return new SqlStatementScanner(rawSql).scan();
    }

    private static String normalizeStatement(String statement) {
        String normalized =
                statement
                        .lines()
                        .map(String::strip)
                        .filter(line -> !line.isBlank())
                        .filter(line -> !line.startsWith("--"))
                        .collect(joining("\n"));
        return normalized.startsWith(ALTER_TABLE_PREFIX)
                ? normalized.replace('\n', ' ')
                : normalized;
    }

    private static boolean isApplicationDdl(String statement) {
        return isTableConstraint(statement)
                || SIMPLE_DDL_PREFIXES.stream().anyMatch(statement::startsWith);
    }

    private static boolean isTableConstraint(String statement) {
        return statement.startsWith(ALTER_TABLE_PREFIX) && statement.contains(" ADD CONSTRAINT ");
    }

    private static int statementGroup(String statement) {
        if (statement.startsWith(CREATE_EXTENSION_PREFIX)) {
            return 0;
        }
        if (statement.startsWith(CREATE_TABLE_PREFIX)) {
            return 1;
        }
        if (statement.startsWith(ALTER_TABLE_PREFIX)) {
            return 2;
        }
        if (statement.startsWith(CREATE_INDEX_PREFIX)
                || statement.startsWith(CREATE_UNIQUE_INDEX_PREFIX)) {
            return 3;
        }
        if (statement.startsWith(CREATE_FUNCTION_PREFIX)) {
            return 4;
        }
        return 5;
    }

    private static final class SqlStatementScanner {

        private final String sql;
        private final StringBuilder current = new StringBuilder();
        private final List<String> statements = new ArrayList<>();
        private int index;
        private boolean inSingleQuote;
        private boolean inLineComment;
        private @Nullable String dollarTag;

        private SqlStatementScanner(String sql) {
            this.sql = sql;
        }

        private List<String> scan() {
            while (index < sql.length()) {
                step();
            }
            if (!current.isEmpty()) {
                statements.add(current.toString());
            }
            return statements;
        }

        private void step() {
            if (inLineComment) {
                consumeLineComment();
                return;
            }
            if (inSingleQuote) {
                consumeSingleQuote();
                return;
            }
            if (dollarTag != null) {
                consumeDollarQuote(dollarTag);
                return;
            }
            consumeTopLevel();
        }

        private void consumeLineComment() {
            char ch = sql.charAt(index);
            current.append(ch);
            index++;
            if (ch == '\n') {
                inLineComment = false;
            }
        }

        private void consumeSingleQuote() {
            char ch = sql.charAt(index);
            current.append(ch);
            index++;
            if (ch != '\'') {
                return;
            }
            if (index < sql.length() && sql.charAt(index) == '\'') {
                current.append('\'');
                index++;
                return;
            }
            inSingleQuote = false;
        }

        private void consumeDollarQuote(String activeTag) {
            if (sql.startsWith(activeTag, index)) {
                current.append(activeTag);
                index += activeTag.length();
                dollarTag = null;
                return;
            }
            current.append(sql.charAt(index));
            index++;
        }

        private void consumeTopLevel() {
            char ch = sql.charAt(index);
            if (ch == '-' && index + 1 < sql.length() && sql.charAt(index + 1) == '-') {
                inLineComment = true;
                current.append("--");
                index += 2;
                return;
            }
            if (ch == '\'') {
                inSingleQuote = true;
                current.append(ch);
                index++;
                return;
            }
            if (ch == '$') {
                String tag = readDollarTag();
                if (tag != null) {
                    dollarTag = tag;
                    current.append(tag);
                    index += tag.length();
                    return;
                }
            }
            if (ch == ';') {
                statements.add(current.toString());
                current.setLength(0);
                index++;
                return;
            }
            current.append(ch);
            index++;
        }

        private @Nullable String readDollarTag() {
            int cursor = index + 1;
            if (cursor >= sql.length()) {
                return null;
            }
            char first = sql.charAt(cursor);
            if (first == '$') {
                return "$$";
            }
            if (!isTagStart(first)) {
                return null;
            }
            cursor++;
            while (cursor < sql.length() && isTagPart(sql.charAt(cursor))) {
                cursor++;
            }
            if (cursor < sql.length() && sql.charAt(cursor) == '$') {
                return sql.substring(index, cursor + 1);
            }
            return null;
        }

        private static boolean isTagStart(char ch) {
            return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || ch == '_';
        }

        private static boolean isTagPart(char ch) {
            return isTagStart(ch) || (ch >= '0' && ch <= '9');
        }
    }
}
