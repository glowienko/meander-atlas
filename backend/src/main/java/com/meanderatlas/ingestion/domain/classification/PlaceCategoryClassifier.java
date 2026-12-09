package com.meanderatlas.ingestion.domain.classification;

import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.shared.PlaceCategory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class PlaceCategoryClassifier {

    private static final String RULES_RESOURCE = "/classification/category-keywords.tsv";
    private static final String WORD_START = "(?:^|[^a-z0-9])(?:";
    private static final String WORD_END = ")(?:$|[^a-z0-9])";
    private static final String RAW_WORD_START = "(?:^|[^\\p{L}0-9])(?:";
    private static final String RAW_WORD_END = ")(?:$|[^\\p{L}0-9])";
    private static final String SUFFIX_START = "(?:^|[a-z0-9\\s-])(?:";
    private static final PlaceClassification UNCATEGORIZED =
            PlaceClassification.heuristic(PlaceCategory.UNCATEGORIZED, null);

    private static final List<KeywordRule> RULES = loadRules();

    private PlaceCategoryClassifier() {}

    public static PlaceClassification classify(
            String name, @Nullable String note, @Nullable String tags) {
        Objects.requireNonNull(name, "name must not be null");
        PlaceClassification fromName = classifyText(name);
        if (fromName.category() != PlaceCategory.UNCATEGORIZED) {
            return fromName;
        }
        String secondary =
                Stream.of(note, tags)
                        .map(TextNormalizer::trimToNull)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(" "));
        return secondary.isEmpty() ? UNCATEGORIZED : classifyText(secondary);
    }

    private static PlaceClassification classifyText(String text) {
        String trimmed = TextNormalizer.trimToNull(text);
        if (trimmed == null) {
            return UNCATEGORIZED;
        }
        String loweredRaw = trimmed.toLowerCase(Locale.ROOT);
        String folded = TextNormalizer.normalizeFolded(trimmed);
        return RULES.stream()
                .filter(rule -> rule.matches(folded, loweredRaw))
                .findFirst()
                .map(KeywordRule::toClassification)
                .orElse(UNCATEGORIZED);
    }

    private static List<KeywordRule> loadRules() {
        InputStream stream = PlaceCategoryClassifier.class.getResourceAsStream(RULES_RESOURCE);
        if (stream == null) {
            throw new IllegalStateException("Missing classifier rules resource: " + RULES_RESOURCE);
        }
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty())
                    .map(PlaceCategoryClassifier::parseRule)
                    .toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Failed to load classifier rules: " + RULES_RESOURCE, ex);
        }
    }

    private static KeywordRule parseRule(String line) {
        String[] parts = line.split("\t", -1);
        if (parts.length < 3 || parts.length > 4) {
            throw new IllegalStateException("Invalid classifier rule line: " + line);
        }
        PlaceCategory category = PlaceCategory.valueOf(parts[0]);
        String subcategory = parts[1].isEmpty() ? null : parts[1];
        String[] keywords = parts[2].split("\\|", -1);
        String mode = parts.length == 4 ? parts[3] : "WORDS";
        return switch (mode) {
            case "WORDS" ->
                    compileRule(category, subcategory, WORD_START, WORD_END, true, keywords);
            case "RAW_WORDS" ->
                    compileRule(
                            category, subcategory, RAW_WORD_START, RAW_WORD_END, false, keywords);
            case "SUFFIXES" ->
                    compileRule(category, subcategory, SUFFIX_START, WORD_END, true, keywords);
            default -> throw new IllegalStateException("Unknown classifier rule mode: " + mode);
        };
    }

    private static KeywordRule compileRule(
            PlaceCategory category,
            @Nullable String subcategory,
            String prefix,
            String suffix,
            boolean matchFolded,
            String... keywords) {
        String joined =
                Arrays.stream(keywords).map(Pattern::quote).collect(Collectors.joining("|"));
        return new KeywordRule(
                category, subcategory, Pattern.compile(prefix + joined + suffix), matchFolded);
    }

    private record KeywordRule(
            PlaceCategory category,
            @Nullable String subcategory,
            Pattern pattern,
            boolean matchFolded) {

        boolean matches(String folded, String loweredRaw) {
            return pattern.matcher(matchFolded ? folded : loweredRaw).find();
        }

        PlaceClassification toClassification() {
            return PlaceClassification.heuristic(category, subcategory);
        }
    }
}
