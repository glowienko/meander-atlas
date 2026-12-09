package com.meanderatlas;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiExportTest implements PostgisContainer {

    private static final String PATHS_FIELD = "paths";
    private static final String CONTENT_FIELD = "content";
    private static final String SCHEMA_FIELD = "schema";
    private static final String TRAILING_NEWLINE = "\n";
    private static final String EMPTY_VALUE = "—";
    private static final Set<String> HTTP_METHODS =
            Arrays.stream(HttpMethod.values())
                    .map(method -> method.name().toLowerCase(Locale.ROOT))
                    .collect(toUnmodifiableSet());

    @LocalServerPort private int port;

    @Test
    void exportsDeterministicOpenApiContract() throws IOException {
        RestClient client =
                RestClient.builder().baseUrl(TestEnvironment.localhostUrl(port)).build();
        String rawSpec =
                client.get().uri(TestEnvironment.API_DOCS_PATH).retrieve().body(String.class);

        assertThat(rawSpec).isNotBlank();

        JsonMapper mapper = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
        JsonNode root = mapper.readTree(rawSpec);
        JsonNode paths = root.path(PATHS_FIELD);
        assertThat(paths.has(TestEnvironment.ATLAS_HEALTH_PATH)).isTrue();
        assertThat(paths.has(TestEnvironment.ACTUATOR_LIVENESS_PATH)).isFalse();
        assertThat(paths.has(TestEnvironment.ACTUATOR_READINESS_PATH)).isFalse();

        String formatted = mapper.writeValueAsString(root) + TRAILING_NEWLINE;
        Path outputPath =
                Path.of(TestEnvironment.CONTRACTS_OPENAPI_PATH).toAbsolutePath().normalize();
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, formatted, StandardCharsets.UTF_8);

        Path endpointsPath =
                Path.of(TestEnvironment.CONTRACTS_ENDPOINTS_PATH).toAbsolutePath().normalize();
        Files.createDirectories(endpointsPath.getParent());
        Files.writeString(endpointsPath, endpointIndex(paths), StandardCharsets.UTF_8);
    }

    private static String endpointIndex(JsonNode paths) {
        String header =
                """
                # MeanderAtlas REST Endpoints

                | Method | Path | Query / Request | Response | Operation / Controller |
                |---|---|---|---|---|
                """;
        String rows =
                paths.properties().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .flatMap(OpenApiExportTest::endpointRows)
                        .collect(joining(TRAILING_NEWLINE, "", TRAILING_NEWLINE));
        return header + rows;
    }

    private static Stream<String> endpointRows(Map.Entry<String, JsonNode> path) {
        return path.getValue().properties().stream()
                .filter(operation -> HTTP_METHODS.contains(operation.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .map(operation -> endpointRow(path.getKey(), operation));
    }

    private static String endpointRow(String path, Map.Entry<String, JsonNode> operationEntry) {
        JsonNode operation = operationEntry.getValue();
        return "| %s | %s | %s | %s | %s |"
                .formatted(
                        operationEntry.getKey().toUpperCase(Locale.ROOT),
                        path,
                        requestInputs(operation),
                        response(operation),
                        operationAndController(operation));
    }

    private static String requestInputs(JsonNode operation) {
        Stream<String> queryInputs =
                operation
                        .path("parameters")
                        .valueStream()
                        .filter(parameter -> parameter.path("in").asString().equals("query"))
                        .map(parameter -> parameter.path("name").asString())
                        .sorted();
        Stream<String> bodyInputs = mediaTypes(operation.path("requestBody").path(CONTENT_FIELD));
        String formatted = Stream.concat(queryInputs, bodyInputs).collect(joining(", "));
        return formatted.isEmpty() ? EMPTY_VALUE : formatted;
    }

    private static String response(JsonNode operation) {
        return operation.path("responses").properties().stream()
                .filter(response -> response.getKey().startsWith("2"))
                .min(Map.Entry.comparingByKey())
                .map(response -> {
                    String content =
                            mediaTypes(response.getValue().path(CONTENT_FIELD))
                                    .collect(joining(", "));
                    return response.getKey() + (content.isEmpty() ? "" : " " + content);
                })
                .orElse(EMPTY_VALUE);
    }

    private static Stream<String> mediaTypes(JsonNode content) {
        return content.properties().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(OpenApiExportTest::formatMediaType)
                .filter(value -> !value.isEmpty());
    }

    private static String formatMediaType(Map.Entry<String, JsonNode> entry) {
        String mediaType = entry.getKey();
        JsonNode schema = entry.getValue().path(SCHEMA_FIELD);
        String name = schemaName(schema);
        if (mediaType.equals(MediaType.APPLICATION_JSON_VALUE)) {
            return name;
        }
        if (name.isEmpty() || schema.path("format").asString().equals("binary")) {
            return mediaType;
        }
        return mediaType + " (" + name + ")";
    }

    private static String schemaName(JsonNode schema) {
        String reference = schema.path("$ref").asString();
        if (!reference.isEmpty()) {
            return reference.substring(reference.lastIndexOf('/') + 1);
        }
        JsonNode type = schema.path("type");
        if (type.isArray()) {
            return type.valueStream().map(JsonNode::asString).collect(joining(" | "));
        }
        if (type.asString().equals("array")) {
            return schemaName(schema.path("items")) + "[]";
        }
        return type.asString();
    }

    private static String operationAndController(JsonNode operation) {
        String operationName = operation.path("operationId").asString();
        String tag = operation.path("tags").path(0).asString();
        String controller =
                Arrays.stream(tag.split("-"))
                        .filter(part -> !part.isEmpty())
                        .map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1))
                        .collect(joining());
        return operationName + " / " + controller;
    }
}
