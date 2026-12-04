package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.ingestion.application.BackfillHeuristicCategories;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BackfillHeuristicCategoriesE2eTest implements PostgisContainer {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired private NamedParameterJdbcTemplate jdbc;
    @Autowired private BackfillHeuristicCategories backfillHeuristicCategories;

    @BeforeEach
    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
    }

    @Test
    void backfillsUncategorizedHeuristicPlacesWithoutTouchingManualOrOpenCatalogRows() {
        UUID airportId = insertPlace("Port lotniczy Fuerteventura", "UNCATEGORIZED", "HEURISTIC");
        UUID mercadonaId = insertPlace("Mercadona", "UNCATEGORIZED", "HEURISTIC");
        UUID trailId = insertPlace("Camino Natural de Fuerteventura", "UNCATEGORIZED", "HEURISTIC");
        UUID manualId = insertPlace("Mercadona Manual", "UNCATEGORIZED", "MANUAL");
        UUID catalogId = insertPlace("Mercadona Catalog", "SHOPPING", "OPEN_CATALOG");

        int updated = backfillHeuristicCategories.execute();

        assertThat(updated).isEqualTo(3);
        assertThat(categoryOf(airportId)).isEqualTo("TRANSPORT:airport");
        assertThat(categoryOf(mercadonaId)).isEqualTo("GROCERIES:supermarket");
        assertThat(categoryOf(trailId)).isEqualTo("NATURE_PARK:trail");
        assertThat(categoryOf(manualId)).isEqualTo("UNCATEGORIZED:");
        assertThat(categoryOf(catalogId)).isEqualTo("SHOPPING:");
        assertThat(backfillHeuristicCategories.execute()).isZero();
    }

    private UUID insertPlace(String name, String category, String categorySource) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO places
                    (id, user_id, canonical_name, geom, coord_source,
                     category, category_source, derived_role)
                VALUES
                    (:id, :userId, :name, ST_SetSRID(ST_MakePoint(-13.8638, 28.4527), 4326),
                     'TAKEOUT', :category, :categorySource, 'BACKLOG')
                """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("userId", USER_ID)
                        .addValue("name", name)
                        .addValue("category", category)
                        .addValue("categorySource", categorySource));
        return id;
    }

    private String categoryOf(UUID id) {
        return Objects.requireNonNull(
                jdbc.queryForObject(
                        "SELECT category || ':' || COALESCE(subcategory, '') FROM places WHERE id = :id",
                        Map.of("id", id),
                        String.class));
    }
}
