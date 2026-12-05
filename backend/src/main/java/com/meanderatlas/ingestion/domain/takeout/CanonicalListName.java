package com.meanderatlas.ingestion.domain.takeout;

import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.shared.ListKind;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

public final class CanonicalListName {

    public static final String IMPORTANT_PLACES = "Ważne miejsca";
    public static final String WANT_TO_GO = "Chcę odwiedzić";
    public static final String FAVORITES = "Ulubione miejsca";
    public static final String REVIEWS = "Moje opinie z Google Maps";

    private static final Pattern DUPLICATE_SUFFIX_PATTERN = Pattern.compile("\\s*\\(\\d+\\)$");

    private static final Map<String, String> CANONICAL_BY_FOLDED_SOURCE =
            Map.ofEntries(
                    Map.entry("zapisane miejsca", IMPORTANT_PLACES),
                    Map.entry("saved places", IMPORTANT_PLACES),
                    Map.entry("starred places", IMPORTANT_PLACES),
                    Map.entry("miejsca oznaczone gwiazdka", IMPORTANT_PLACES),
                    Map.entry("wazne miejsca", IMPORTANT_PLACES),
                    Map.entry("chce odwiedzic", WANT_TO_GO),
                    Map.entry("want to go", WANT_TO_GO),
                    Map.entry("ulubione miejsca", FAVORITES),
                    Map.entry("ulubione", FAVORITES),
                    Map.entry("favorite places", FAVORITES),
                    Map.entry("favourite places", FAVORITES),
                    Map.entry("favorite", FAVORITES),
                    Map.entry("favourite", FAVORITES),
                    Map.entry("favorites", FAVORITES),
                    Map.entry("favourites", FAVORITES),
                    Map.entry("google reviews", REVIEWS),
                    Map.entry("moje opinie z google maps", REVIEWS));

    private static final Map<String, ListKind> KIND_BY_CANONICAL_NAME =
            Map.of(
                    IMPORTANT_PLACES, ListKind.STARRED,
                    WANT_TO_GO, ListKind.WANT_TO_GO,
                    FAVORITES, ListKind.FAVORITE);

    private CanonicalListName() {}

    public static String canonicalize(String rawName) {
        Objects.requireNonNull(rawName, "rawName must not be null");
        String normalized = TextNormalizer.normalizeSpaces(rawName);
        if (normalized.isEmpty()) {
            return IMPORTANT_PLACES;
        }
        return CANONICAL_BY_FOLDED_SOURCE.getOrDefault(foldedKey(normalized), normalized);
    }

    public static Optional<ListKind> kindOf(String listName) {
        Objects.requireNonNull(listName, "listName must not be null");
        return Optional.ofNullable(KIND_BY_CANONICAL_NAME.get(listName));
    }

    private static String foldedKey(String rawName) {
        return DUPLICATE_SUFFIX_PATTERN
                .matcher(TextNormalizer.normalizeFolded(rawName))
                .replaceFirst("")
                .trim();
    }
}
