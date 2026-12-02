package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.TestEnvironment;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Tag("e2e")
@Testcontainers
class ReclassifyGobekliTepeMigrationTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLACE_ID = UUID.fromString("9cfb413d-505f-432c-89f2-1f25907d45ba");
    private static final String GOBEKLI_OSM_ID = "way/124331302";

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(
                    DockerImageName.parse(TestEnvironment.POSTGIS_IMAGE)
                            .asCompatibleSubstituteFor(TestEnvironment.POSTGRES_COMPATIBLE_IMAGE));

    private static NamedParameterJdbcTemplate jdbc;

    @BeforeAll
    static void reclassifiesTheAlreadyEnrichedGobekliRow() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new NamedParameterJdbcTemplate(dataSource);
        migrate(dataSource, "8");
        jdbc.update(
                """
                INSERT INTO places (
                    id, user_id, canonical_name, geom, coord_source, osm_id,
                    category, subcategory, category_source, derived_role
                )
                VALUES (
                    :id, :userId, 'Göbekli Tepe',
                    ST_SetSRID(ST_MakePoint(38.9220886, 37.2238521), 4326),
                    'OPEN_CATALOG', :osmId,
                    'NATURE_PARK', 'nature_reserve', 'OPEN_CATALOG', 'BACKLOG'
                )
                """,
                Map.of("id", PLACE_ID, "userId", USER_ID, "osmId", GOBEKLI_OSM_ID));
        migrate(dataSource, "latest");
    }

    @Test
    void storesTheCorrectedArchaeologicalCategory() {
        String category =
                jdbc.queryForObject(
                        "SELECT category FROM places WHERE id = :id",
                        Map.of("id", PLACE_ID),
                        String.class);
        String subcategory =
                jdbc.queryForObject(
                        "SELECT subcategory FROM places WHERE id = :id",
                        Map.of("id", PLACE_ID),
                        String.class);
        String categorySource =
                jdbc.queryForObject(
                        "SELECT category_source FROM places WHERE id = :id",
                        Map.of("id", PLACE_ID),
                        String.class);

        assertThat(category).isEqualTo("LANDMARK");
        assertThat(subcategory).isEqualTo("archaeological_site");
        assertThat(categorySource).isEqualTo("OPEN_CATALOG");
    }

    private static void migrate(DriverManagerDataSource dataSource, String target) {
        Flyway.configure().dataSource(dataSource).target(target).load().migrate();
    }
}
