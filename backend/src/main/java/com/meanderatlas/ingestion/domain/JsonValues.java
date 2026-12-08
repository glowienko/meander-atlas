package com.meanderatlas.ingestion.domain;

import com.meanderatlas.shared.TextValues;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

public final class JsonValues {

    private JsonValues() {}

    public static @Nullable String textOrNull(JsonNode node) {
        return node.isString() ? TextValues.trimToNull(node.stringValue()) : null;
    }

    public static @Nullable Double doubleOrNull(JsonNode node) {
        return node.isNumber() ? Double.valueOf(node.doubleValue()) : null;
    }

    public static @Nullable Instant parseInstant(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw).toInstant();
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }
}
