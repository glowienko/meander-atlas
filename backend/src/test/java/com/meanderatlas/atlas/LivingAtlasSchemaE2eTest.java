package com.meanderatlas.atlas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@Tag("e2e")
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LivingAtlasSchemaE2eTest {

    private static final List<String> EXPECTED_TABLES =
            List.of(
                    "region_boundaries",
                    "places",
                    "place_visit_state",
                    "place_memberships",
                    "import_batches",
                    "import_records",
                    "resolution_jobs",
                    "list_preferences");
    private static final List<String> EXPECTED_INDEXES =
            List.of(
                    "idx_region_boundaries_geom",
                    "idx_region_boundaries_simplified_geom",
                    "idx_region_boundaries_geog",
                    "idx_places_geom",
                    "idx_places_geog",
                    "idx_places_canonical_name_trgm",
                    "uq_places_user_google_place_id",
                    "uq_places_user_google_cid",
                    "idx_resolution_jobs_pending_queue",
                    "idx_resolution_jobs_type_status_next_run",
                    "uq_resolution_jobs_active_enrichment",
                    "idx_place_memberships_user_list");

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final double KRAKOW_LNG = 19.935412;
    private static final double KRAKOW_LAT = 50.054049;
    private static final long SAMPLE_CID = 536870913L;
    private static final double MIN_SIMILARITY = 0.45;
    private static final String SAMPLE_POLYGON_WKT =
            "MULTIPOLYGON(((19.0 49.5, 21.0 49.5, 21.0 50.5, 19.0 50.5, 19.0 49.5)))";

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @AfterEach
    void cleanupTestRows() {
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM import_batches WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update(
                "DELETE FROM region_boundaries WHERE code IN (:codes)",
                Map.of("codes", List.of("PL-12", "PL-KRK")));
    }

    @Test
    void migratesAllLivingAtlasTablesIndexesAndPgTrgm() {
        List<@Nullable String> actualTables =
                jdbc.queryForList(
                        """
                        SELECT table_name
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                          AND table_name IN (:tables)
                        """,
                        Map.of("tables", EXPECTED_TABLES),
                        String.class);
        List<@Nullable String> actualIndexes =
                jdbc.queryForList(
                        """
                        SELECT indexname
                        FROM pg_indexes
                        WHERE schemaname = 'public'
                          AND indexname IN (:indexes)
                        """,
                        Map.of("indexes", EXPECTED_INDEXES),
                        String.class);
        Double trigramScore =
                jdbc.queryForObject(
                        "SELECT similarity(:leftTitle, :rightTitle)",
                        Map.of(
                                "leftTitle", "Wawel Royal Castle",
                                "rightTitle", "Wawel Castle"),
                        Double.class);

        assertThat(actualTables).containsExactlyInAnyOrderElementsOf(EXPECTED_TABLES);
        assertThat(actualIndexes).containsExactlyInAnyOrderElementsOf(EXPECTED_INDEXES);
        assertThat(trigramScore).isNotNull().isGreaterThanOrEqualTo(MIN_SIMILARITY);
    }

    @Test
    void unifiesListsPerUserAndKeepsProvenanceOnlyOnImports() {
        assertThat(columnsOf("place_memberships"))
                .containsExactlyInAnyOrder(
                        "id",
                        "place_id",
                        "user_id",
                        "list_name",
                        "list_kind",
                        "note",
                        "tags",
                        "source_url",
                        "saved_at");
        assertThat(columnsOf("list_preferences"))
                .containsExactlyInAnyOrder(
                        "user_id", "list_name", "color_hex", "hidden", "updated_at");
        assertThat(columnsOf("import_batches")).contains("google_account");
        assertThat(columnsOf("import_records")).contains("google_account");
        assertThat(columnsOf("place_memberships"))
                .doesNotContain("account", "account_label", "google_account");
        assertThat(columnsOf("list_preferences"))
                .doesNotContain("account", "account_label", "google_account");
        assertThat(columnsOf("import_batches")).doesNotContain("account_label");
        assertThat(columnsOf("import_records")).doesNotContain("account_label");

        assertThat(
                        uniqueKeyColumns(
                                "place_memberships", "place_memberships_place_id_list_name_key"))
                .containsExactly("place_id", "list_name");
        assertThat(
                        uniqueKeyColumns(
                                "import_batches",
                                "import_batches_user_id_google_account_content_sha256_key"))
                .containsExactly("user_id", "google_account", "content_sha256");
        assertThat(indexExists("idx_place_memberships_user_account")).isFalse();
        assertThat(constraintExists("place_memberships_place_id_account_label_list_name_key"))
                .isFalse();
        assertThat(indexExists("idx_place_memberships_user_list")).isTrue();

        UUID placeId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, 'Unified List Place',
                     ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     'LANDMARK', 'HEURISTIC', 'MUST_SEE')
                """,
                Map.of("id", placeId, "userId", USER_ID, "lng", KRAKOW_LNG, "lat", KRAKOW_LAT));
        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind)
                VALUES
                    (:id, :placeId, :userId, 'Want to go', 'WANT_TO_GO')
                """,
                Map.of("id", UUID.randomUUID(), "placeId", placeId, "userId", USER_ID));

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO place_memberships
                                    (id, place_id, user_id, list_name, list_kind)
                                VALUES
                                    (:id, :placeId, :userId, 'Want to go', 'STARRED')
                                """,
                                Map.of(
                                        "id", UUID.randomUUID(),
                                        "placeId", placeId,
                                        "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID batchId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO import_batches
                    (id, user_id, google_account, content_sha256, source_type, status, record_count)
                VALUES
                    (:id, :userId, 'schema-import-a', 'sha256-unified', 'LOCAL_DIRECTORY', 'COMPLETED', 1)
                """,
                Map.of("id", batchId, "userId", USER_ID));

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO import_batches
                                    (id, user_id, google_account, content_sha256, source_type, status, record_count)
                                VALUES
                                    (:id, :userId, 'schema-import-a', 'sha256-unified', 'LOCAL_DIRECTORY', 'COMPLETED', 1)
                                """,
                                Map.of("id", UUID.randomUUID(), "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private boolean indexExists(String indexName) {
        Integer count =
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)::int
                        FROM pg_indexes
                        WHERE schemaname = 'public'
                          AND indexname = :indexName
                        """,
                        Map.of("indexName", indexName),
                        Integer.class);
        return count != null && count > 0;
    }

    private boolean constraintExists(String constraintName) {
        Integer count =
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)::int
                        FROM information_schema.table_constraints
                        WHERE constraint_schema = 'public'
                          AND constraint_name = :constraintName
                        """,
                        Map.of("constraintName", constraintName),
                        Integer.class);
        return count != null && count > 0;
    }

    private List<@Nullable String> columnsOf(String tableName) {
        return jdbc.queryForList(
                """
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name = :tableName
                ORDER BY ordinal_position
                """,
                Map.of("tableName", tableName),
                String.class);
    }

    private List<@Nullable String> uniqueKeyColumns(String tableName, String constraintName) {
        return jdbc.queryForList(
                """
                SELECT kcu.column_name
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                  ON kcu.constraint_name = tc.constraint_name
                 AND kcu.table_schema = tc.table_schema
                WHERE tc.constraint_type = 'UNIQUE'
                  AND tc.table_schema = 'public'
                  AND tc.table_name = :tableName
                  AND tc.constraint_name = :constraintName
                ORDER BY kcu.ordinal_position
                """,
                Map.of("tableName", tableName, "constraintName", constraintName),
                String.class);
    }

    @Test
    void enforcesSpatialContainmentForeignKeysAndCheckConstraints() {
        UUID admin1Id = UUID.randomUUID();
        UUID cityRegionId = UUID.randomUUID();
        UUID placeId = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        UUID recordId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        jdbc.update(
                """
                INSERT INTO region_boundaries
                    (id, region_level, code, country_code, name, geom, simplified_geom)
                VALUES
                    (:id, 'ADMIN1', 'PL-12', 'PL', 'Malopolskie',
                     ST_GeomFromText(:wkt, 4326), ST_GeomFromText(:wkt, 4326))
                """,
                Map.of("id", admin1Id, "wkt", SAMPLE_POLYGON_WKT));

        jdbc.update(
                """
                INSERT INTO region_boundaries
                    (id, region_level, code, country_code, name, geom, simplified_geom)
                VALUES
                    (:id, 'CITY', 'PL-KRK', 'PL', 'Krakow',
                     ST_GeomFromText(:wkt, 4326), ST_GeomFromText(:wkt, 4326))
                """,
                Map.of("id", cityRegionId, "wkt", SAMPLE_POLYGON_WKT));

        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source, google_place_id, google_cid,
                     category, subcategory, category_source, derived_role, country_code, admin1_id, city_name)
                VALUES
                    (:id, :userId, 'Wawel Cathedral',
                     ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT',
                     'ChIJ-wawel-schema-test', :cid,
                     'SACRAL', 'cathedral', 'HEURISTIC', 'MUST_SEE', 'PL', :admin1Id, 'Krakow')
                """,
                new MapSqlParameterSource()
                        .addValue("id", placeId)
                        .addValue("userId", USER_ID)
                        .addValue("lng", KRAKOW_LNG)
                        .addValue("lat", KRAKOW_LAT)
                        .addValue("cid", SAMPLE_CID)
                        .addValue("admin1Id", admin1Id));

        Boolean contained =
                jdbc.queryForObject(
                        """
                        SELECT ST_Contains(r.geom, p.geom)
                        FROM region_boundaries r
                        JOIN places p ON p.admin1_id = r.id
                        WHERE p.id = :placeId
                        """,
                        Map.of("placeId", placeId),
                        Boolean.class);
        assertThat(contained).isTrue();

        jdbc.update(
                """
                INSERT INTO place_visit_state (place_id, user_id, status, source, visit_count)
                VALUES (:placeId, :userId, 'VISITED', 'REVIEW', 1)
                """,
                Map.of("placeId", placeId, "userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO place_memberships
                    (id, place_id, user_id, list_name, list_kind)
                VALUES
                    (:id, :placeId, :userId, 'Starred', 'STARRED')
                """,
                Map.of("id", UUID.randomUUID(), "placeId", placeId, "userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO import_batches
                    (id, user_id, google_account, content_sha256, source_type, status, record_count)
                VALUES
                    (:id, :userId, 'account-1', 'sha256-schema-test', 'LOCAL_DIRECTORY', 'COMPLETED', 1)
                """,
                Map.of("id", batchId, "userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO import_records
                    (id, batch_id, user_id, google_account, record_type, source_file, payload_json)
                VALUES
                    (:id, :batchId, :userId, 'account-1', 'SAVED_CSV', 'Want to go.csv', '{}'::jsonb)
                """,
                Map.of("id", recordId, "batchId", batchId, "userId", USER_ID));

        jdbc.update(
                """
                INSERT INTO resolution_jobs
                    (id, user_id, import_record_id, place_id, job_type, status, attempts)
                VALUES
                    (:id, :userId, :importRecordId, :placeId, 'OPEN_CATALOG_ENRICH', 'PENDING', 0)
                """,
                Map.of(
                        "id", jobId,
                        "userId", USER_ID,
                        "importRecordId", recordId,
                        "placeId", placeId));

        UUID claimedJobId =
                jdbc.queryForObject(
                        """
                        SELECT id FROM resolution_jobs
                        WHERE status = 'PENDING' AND next_run_at <= now()
                        ORDER BY next_run_at ASC
                        FOR UPDATE SKIP LOCKED
                        LIMIT 1
                        """,
                        Map.of(),
                        UUID.class);
        assertThat(claimedJobId).isEqualTo(jobId);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO places
                                    (id, user_id, canonical_name, category, category_source, derived_role)
                                VALUES
                                    (:id, :userId, 'Bad Category', 'INVALID', 'HEURISTIC', 'BACKLOG')
                                """,
                                Map.of("id", UUID.randomUUID(), "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO places
                                    (id, user_id, canonical_name, google_place_id,
                                     category, category_source, derived_role)
                                VALUES
                                    (:id, :userId, 'Duplicate PlaceId', 'ChIJ-wawel-schema-test',
                                     'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG')
                                """,
                                Map.of("id", UUID.randomUUID(), "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                UPDATE place_visit_state
                                SET visit_count = 0
                                WHERE place_id = :placeId
                                """,
                                Map.of("placeId", placeId)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO places
                                    (id, user_id, canonical_name, coord_source,
                                     category, category_source, derived_role)
                                VALUES
                                    (:id, :userId, 'Missing Expiry', 'GOOGLE_TEMP',
                                     'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG')
                                """,
                                Map.of("id", UUID.randomUUID(), "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID approxPlaceId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, 'Approx S2 Place',
                     ST_SetSRID(ST_MakePoint(:lng, :lat), 4326), 'TAKEOUT_S2_APPROX',
                     'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG')
                """,
                Map.of(
                        "id",
                        approxPlaceId,
                        "userId",
                        USER_ID,
                        "lng",
                        KRAKOW_LNG,
                        "lat",
                        KRAKOW_LAT));

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO places
                                    (id, user_id, canonical_name, coord_source,
                                     category, category_source, derived_role)
                                VALUES
                                    (:id, :userId, 'Invalid Coord Source', 'INVALID_SOURCE',
                                     'UNCATEGORIZED', 'HEURISTIC', 'BACKLOG')
                                """,
                                Map.of("id", UUID.randomUUID(), "userId", USER_ID)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() ->
                        jdbc.update(
                                """
                                INSERT INTO resolution_jobs
                                    (id, user_id, import_record_id, place_id, job_type, status, attempts)
                                VALUES
                                    (:id, :userId, NULL, :placeId, 'OPEN_CATALOG_ENRICH', 'PENDING', 0)
                                """,
                                Map.of(
                                        "id",
                                        UUID.randomUUID(),
                                        "userId",
                                        USER_ID,
                                        "placeId",
                                        placeId)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
