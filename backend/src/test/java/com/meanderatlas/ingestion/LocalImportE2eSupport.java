package com.meanderatlas.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.TestEnvironment;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.AtlasPlacesResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.web.client.RestClient;

abstract class LocalImportE2eSupport {

    protected static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    LocalImportE2eSupport() {}

    protected static RestClient client(int port) {
        return RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
    }

    protected static void registerImportProperties(
            DynamicPropertyRegistry registry, Path tempRoot) {
        registry.add("app.boundaries-dir", () -> tempRoot.resolve("boundaries").toString());
        registry.add("app.boundaries-auto-seed", () -> "false");
        registry.add("app.imports-dir", () -> tempRoot.resolve("imports").toString());
    }

    protected static void cleanupState(NamedParameterJdbcTemplate jdbc, Path tempRoot)
            throws IOException {
        jdbc.update(
                "DELETE FROM import_batches WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM places WHERE user_id = :userId", Map.of("userId", USER_ID));
        jdbc.update("DELETE FROM region_boundaries", Map.of());
        clearDirectory(tempRoot.resolve("boundaries"));
        clearDirectory(tempRoot.resolve("imports"));
    }

    protected static List<AtlasPlaceView> fetchAllPlaces(RestClient client) {
        AtlasPlacesResponse response =
                client.get().uri("/api/v1/atlas/places").retrieve().body(AtlasPlacesResponse.class);
        assertThat(response).isNotNull();
        return response.places();
    }

    protected static AtlasPlaceView findPlaceByName(List<AtlasPlaceView> places, String name) {
        return places.stream()
                .filter(p -> p.canonicalName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static void clearDirectory(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.compareTo(a))
                    .filter(p -> !p.equals(dir))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ex) {
                            throw new RuntimeException(ex);
                        }
                    });
        }
    }
}
