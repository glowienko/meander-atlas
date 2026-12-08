package com.meanderatlas.shared;

import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

public final class TextValues {

    private TextValues() {}

    public static @Nullable String trimToNull(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String stripSuffixIgnoreCase(String value, String suffix) {
        int suffixStart = value.length() - suffix.length();
        if (suffixStart < 0
                || !value.regionMatches(true, suffixStart, suffix, 0, suffix.length())) {
            return value;
        }
        return value.substring(0, suffixStart);
    }

    public static <T> List<List<T>> chunk(List<T> items, int chunkSize) {
        if (items.isEmpty() || chunkSize <= 0) {
            return List.of();
        }
        return IntStream.iterate(0, start -> start < items.size(), start -> start + chunkSize)
                .mapToObj(start -> items.subList(start, Math.min(start + chunkSize, items.size())))
                .toList();
    }
}
