package com.meanderatlas.ingestion.domain.enrichment;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiMatch;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.UnanchoredLookupTarget;
import com.meanderatlas.ingestion.domain.enrichment.OsmTagCategoryMapper.OsmCategoryMapping;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.CoordinateTextParser;
import com.meanderatlas.shared.GeoDistance;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class OpenPoiMatcher {

    private static final double EXACT_RADIUS_METERS = 600.0;
    private static final double APPROX_RADIUS_METERS = 2500.0;
    private static final double APPROX_AREA_RADIUS_METERS = 25_000.0;
    private static final double APPROX_LOCALITY_RADIUS_METERS = 10_000.0;
    private static final double EXACT_MID_DISTANCE_METERS = 250.0;
    private static final double EXACT_MIN_NAME_NEAR = 0.55;
    private static final double EXACT_MIN_NAME_FAR = 0.72;
    private static final double EXACT_MIN_COMBINED = 0.65;
    private static final double APPROX_MIN_NAME = 0.65;
    private static final double APPROX_MIN_COMBINED = 0.70;
    private static final double AREA_MIN_NAME = 0.85;
    private static final double AREA_MIN_COMBINED = 0.80;
    private static final double LOCALITY_MIN_NAME = 0.90;
    private static final double UNANCHORED_MIN_NAME = 0.80;
    private static final double REVERSE_MAX_DISTANCE_METERS = 1500.0;
    private static final double AMBIGUITY_DISTANCE_METERS = 2000.0;
    private static final double AMBIGUITY_SCORE_DELTA = 0.05;
    private static final double TOKEN_FUZZY_THRESHOLD = 0.85;
    private static final Set<String> GENERIC_PLACEHOLDERS =
            Set.of("dropped pin", "pinned location", "reviewed place", "pinezka", "saved places");
    private static final Set<PlaceCategory> AREA_CATEGORIES =
            Set.of(PlaceCategory.NATURE_PARK, PlaceCategory.WATER, PlaceCategory.MOUNTAIN);
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}\\s]+");
    private static final ScoreProfile EXACT_NEAR_PROFILE =
            new ScoreProfile(0.72, EXACT_MIN_NAME_NEAR, EXACT_MIN_COMBINED);
    private static final ScoreProfile EXACT_FAR_PROFILE =
            new ScoreProfile(0.72, EXACT_MIN_NAME_FAR, EXACT_MIN_COMBINED);
    private static final ScoreProfile LOCALITY_PROFILE =
            new ScoreProfile(1.0, LOCALITY_MIN_NAME, LOCALITY_MIN_NAME);
    private static final ScoreProfile AREA_PROFILE =
            new ScoreProfile(0.90, AREA_MIN_NAME, AREA_MIN_COMBINED);
    private static final ScoreProfile APPROX_PROFILE =
            new ScoreProfile(0.78, APPROX_MIN_NAME, APPROX_MIN_COMBINED);

    private OpenPoiMatcher() {}

    public static boolean isGenericPlaceholder(@Nullable String rawTitle) {
        if (CoordinateTextParser.isCoordinateOnlyText(rawTitle)) {
            return true;
        }
        String folded = normalizeName(rawTitle);
        return folded.isEmpty() || GENERIC_PLACEHOLDERS.contains(folded);
    }

    public static double searchRadiusMeters(PlaceEnrichmentTargetView target) {
        return radiusMeters(
                target.coordSource(),
                target.category(),
                APPROX_LOCALITY_RADIUS_METERS,
                APPROX_RADIUS_METERS);
    }

    public static double fetchRadiusMeters(CoordSource coordSource) {
        return radiusMeters(
                coordSource,
                PlaceCategory.UNCATEGORIZED,
                APPROX_RADIUS_METERS,
                APPROX_RADIUS_METERS);
    }

    public static double providerRadiusMeters(PlaceEnrichmentTargetView target) {
        return radiusMeters(
                target.coordSource(),
                target.category(),
                APPROX_RADIUS_METERS,
                APPROX_RADIUS_METERS);
    }

    public static double titleSimilarity(@Nullable String first, @Nullable String second) {
        return nameSimilarity(normalizeName(first), normalizeName(second));
    }

    public static String normalizeTitle(@Nullable String raw) {
        return normalizeName(raw);
    }

    public static Optional<OpenPoiMatch> matchReverseGeocoded(
            GeoPoint targetCoordinates, List<OpenPoiCandidate> candidates) {
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        return candidates.stream()
                .filter(candidate -> !isGenericPlaceholder(candidate.name()))
                .map(candidate ->
                        new ScoredCandidate(
                                candidate,
                                1.0,
                                1.0,
                                GeoDistance.metersBetween(
                                        targetCoordinates, candidate.coordinates())))
                .filter(scored -> scored.distanceMeters() <= REVERSE_MAX_DISTANCE_METERS)
                .min(
                        Comparator.comparingDouble(ScoredCandidate::distanceMeters)
                                .thenComparing(scored ->
                                        Objects.requireNonNullElse(scored.candidate().osmId(), "")))
                .map(ScoredCandidate::toMatch);
    }

    public static Optional<OpenPoiMatch> matchAnchored(
            PlaceEnrichmentTargetView target, List<OpenPoiCandidate> candidates) {
        if (candidates.isEmpty() || isGenericPlaceholder(target.canonicalName())) {
            return Optional.empty();
        }
        String targetNorm = normalizeName(target.canonicalName());
        boolean exactAnchor = target.coordSource().isExactAnchor();
        double maxRadius = searchRadiusMeters(target);
        return candidates.stream()
                .map(candidate ->
                        scoreAnchored(target, targetNorm, candidate, exactAnchor, maxRadius))
                .flatMap(Optional::stream)
                .min(scoredComparator())
                .map(ScoredCandidate::toMatch);
    }

    public static Optional<OpenPoiMatch> matchUnanchored(
            UnanchoredLookupTarget target, List<OpenPoiCandidate> candidates) {
        if (candidates.isEmpty() || isGenericPlaceholder(target.rawTitle())) {
            return Optional.empty();
        }
        String targetNorm = normalizeName(target.rawTitle());
        String countryHint = TextNormalizer.trimToNull(target.countryHint());
        List<ScoredCandidate> passing =
                candidates.stream()
                        .filter(candidate ->
                                matchesCountryHint(countryHint, candidate.countryCode()))
                        .map(candidate -> scoreUnanchored(targetNorm, candidate))
                        .flatMap(Optional::stream)
                        .sorted(scoredComparator())
                        .toList();
        if (passing.isEmpty()) {
            return Optional.empty();
        }
        if (passing.size() >= 2) {
            ScoredCandidate first = passing.get(0);
            ScoredCandidate second = passing.get(1);
            double separation =
                    GeoDistance.metersBetween(
                            first.candidate().coordinates(), second.candidate().coordinates());
            if (separation > AMBIGUITY_DISTANCE_METERS
                    && (first.combinedScore() - second.combinedScore()) <= AMBIGUITY_SCORE_DELTA) {
                return Optional.empty();
            }
        }
        return Optional.of(passing.getFirst().toMatch());
    }

    private static Optional<ScoredCandidate> scoreAnchored(
            PlaceEnrichmentTargetView target,
            String targetNorm,
            OpenPoiCandidate candidate,
            boolean exactAnchor,
            double maxRadius) {
        PlaceCategory category = target.category();
        double distanceMeters =
                GeoDistance.metersBetween(target.coordinates(), candidate.coordinates());
        boolean locality = LocalityClassifier.isLocality(candidate);
        double effectiveRadius = effectiveRadiusMeters(category, locality, maxRadius);
        if (distanceMeters > effectiveRadius) {
            return Optional.empty();
        }
        if (exactAnchor && AREA_CATEGORIES.contains(category) && locality) {
            return Optional.empty();
        }
        double nameScore = bestNameSimilarity(targetNorm, candidate);
        double distanceScore =
                distanceScore(exactAnchor, category, locality, distanceMeters, effectiveRadius);
        ScoreProfile profile = resolveProfile(exactAnchor, category, locality, distanceMeters);
        if (AREA_PROFILE.equals(profile) && !categoryAgrees(candidate, category)) {
            return Optional.empty();
        }
        return score(profile, candidate, nameScore, distanceScore, distanceMeters);
    }

    private static ScoreProfile resolveProfile(
            boolean exactAnchor, PlaceCategory category, boolean locality, double distanceMeters) {
        if (exactAnchor) {
            return distanceMeters > EXACT_MID_DISTANCE_METERS
                    ? EXACT_FAR_PROFILE
                    : EXACT_NEAR_PROFILE;
        }
        if (category == PlaceCategory.UNCATEGORIZED && locality) {
            return LOCALITY_PROFILE;
        }
        if (!AREA_CATEGORIES.contains(category)) {
            return APPROX_PROFILE;
        }
        return !locality && distanceMeters <= APPROX_RADIUS_METERS ? APPROX_PROFILE : AREA_PROFILE;
    }

    private static Optional<ScoredCandidate> score(
            ScoreProfile profile,
            OpenPoiCandidate candidate,
            double nameScore,
            double distanceScore,
            double distanceMeters) {
        double combined =
                (profile.nameWeight() * nameScore) + ((1.0 - profile.nameWeight()) * distanceScore);
        if (nameScore < profile.minName() || combined < profile.minCombined()) {
            return Optional.empty();
        }
        return Optional.of(new ScoredCandidate(candidate, combined, nameScore, distanceMeters));
    }

    private static Optional<ScoredCandidate> scoreUnanchored(
            String targetNorm, OpenPoiCandidate candidate) {
        double nameScore = bestNameSimilarity(targetNorm, candidate);
        if (nameScore < UNANCHORED_MIN_NAME) {
            return Optional.empty();
        }
        return Optional.of(new ScoredCandidate(candidate, nameScore, nameScore, 0.0));
    }

    private static double radiusMeters(
            CoordSource coordSource,
            PlaceCategory category,
            double uncategorizedRadiusMeters,
            double approxRadiusMeters) {
        if (coordSource.isExactAnchor()) {
            return EXACT_RADIUS_METERS;
        }
        if (AREA_CATEGORIES.contains(category)) {
            return APPROX_AREA_RADIUS_METERS;
        }
        return category == PlaceCategory.UNCATEGORIZED
                ? uncategorizedRadiusMeters
                : approxRadiusMeters;
    }

    private static double effectiveRadiusMeters(
            PlaceCategory category, boolean locality, double maxRadius) {
        return category == PlaceCategory.UNCATEGORIZED && !locality
                ? Math.min(maxRadius, APPROX_RADIUS_METERS)
                : maxRadius;
    }

    private static double distanceScore(
            boolean exactAnchor,
            PlaceCategory category,
            boolean locality,
            double distanceMeters,
            double radiusMeters) {
        boolean areaNear =
                !exactAnchor
                        && AREA_CATEGORIES.contains(category)
                        && !locality
                        && distanceMeters <= APPROX_RADIUS_METERS;
        return 1.0 - (distanceMeters / (areaNear ? APPROX_RADIUS_METERS : radiusMeters));
    }

    private static boolean matchesCountryHint(
            @Nullable String countryHint, @Nullable String candidateCountryCode) {
        if (countryHint == null || candidateCountryCode == null || candidateCountryCode.isBlank()) {
            return true;
        }
        return countryHint.equalsIgnoreCase(candidateCountryCode.trim());
    }

    private static Comparator<ScoredCandidate> scoredComparator() {
        return Comparator.comparingDouble(ScoredCandidate::combinedScore)
                .reversed()
                .thenComparing(Comparator.comparingDouble(ScoredCandidate::nameScore).reversed())
                .thenComparingDouble(ScoredCandidate::distanceMeters)
                .thenComparing(
                        scored -> Objects.requireNonNullElse(scored.candidate().osmId(), ""));
    }

    private static double bestNameSimilarity(String targetNorm, OpenPoiCandidate candidate) {
        Map<String, String> tags = candidate.tags();
        return Stream.concat(
                        Stream.of(
                                candidate.name(),
                                tags.get("name"),
                                tags.get("int_name"),
                                tags.get("alt_name"),
                                tags.get("short_name"),
                                tags.get("official_name")),
                        tags.entrySet().stream()
                                .filter(entry -> entry.getKey().startsWith("name:"))
                                .map(Map.Entry::getValue))
                .filter(Objects::nonNull)
                .map(OpenPoiMatcher::normalizeName)
                .filter(name -> !name.isEmpty())
                .distinct()
                .mapToDouble(candidateNorm -> nameSimilarity(targetNorm, candidateNorm))
                .max()
                .orElse(0.0);
    }

    private static boolean categoryAgrees(OpenPoiCandidate candidate, PlaceCategory expected) {
        return !LocalityClassifier.isLocality(candidate)
                && resolveCategory(candidate.tags()).category() == expected;
    }

    private static OsmTagCategoryMapper.OsmCategoryMapping resolveCategory(
            Map<String, String> tags) {
        return GeoapifyCategoryMapper.mappingOf(tags)
                .orElseGet(() -> OsmTagCategoryMapper.map(tags));
    }

    static double nameSimilarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        if (a.equals(b)) {
            return 1.0;
        }
        List<String> tokensA = tokenize(a);
        List<String> tokensB = tokenize(b);
        if (hasContainmentMatch(a, b, tokensA, tokensB)) {
            return 0.90;
        }
        double tokenDice = computeTokenDice(tokensA, tokensB);
        double levenshteinSim = computeLevenshteinSimilarity(a, b);
        return 0.55 * tokenDice + 0.45 * levenshteinSim;
    }

    private static boolean hasContainmentMatch(
            String a, String b, List<String> tokensA, List<String> tokensB) {
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            return false;
        }
        String shorterStr = a.length() <= b.length() ? a : b;
        String longerStr = a.length() <= b.length() ? b : a;
        if (shorterStr.length() >= 5 && isBoundarySubstring(longerStr, shorterStr)) {
            return true;
        }
        List<String> shorterTokens = tokensA.size() <= tokensB.size() ? tokensA : tokensB;
        List<String> longerTokens = tokensA.size() <= tokensB.size() ? tokensB : tokensA;
        boolean hasSubstantialToken = shorterTokens.stream().anyMatch(token -> token.length() >= 4);
        if (!hasSubstantialToken) {
            return false;
        }
        return shorterTokens.stream().allMatch(longerTokens::contains);
    }

    private static boolean isBoundarySubstring(String longer, String shorter) {
        return longer.equals(shorter)
                || longer.startsWith(shorter + " ")
                || longer.endsWith(" " + shorter)
                || longer.contains(" " + shorter + " ");
    }

    private static double computeTokenDice(List<String> tokensA, List<String> tokensB) {
        if (tokensA.isEmpty() || tokensB.isEmpty()) {
            return 0.0;
        }
        long overlapSum = countFuzzyMatches(tokensA, tokensB) + countFuzzyMatches(tokensB, tokensA);
        return (double) overlapSum / (tokensA.size() + tokensB.size());
    }

    private static long countFuzzyMatches(List<String> source, List<String> target) {
        return source.stream()
                .filter(s ->
                        target.stream()
                                .anyMatch(t ->
                                        computeLevenshteinSimilarity(s, t)
                                                >= TOKEN_FUZZY_THRESHOLD))
                .count();
    }

    private static double computeLevenshteinSimilarity(String a, String b) {
        int maxLen = Math.max(a.length(), b.length());
        return maxLen == 0 ? 1.0 : 1.0 - ((double) levenshteinDistance(a, b) / maxLen);
    }

    private static int levenshteinDistance(String a, String b) {
        int lenA = a.length();
        int lenB = b.length();
        int[] prev = new int[lenB + 1];
        int[] curr = new int[lenB + 1];
        for (int j = 0; j <= lenB; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= lenA; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lenB; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            System.arraycopy(curr, 0, prev, 0, lenB + 1);
        }
        return prev[lenB];
    }

    private static String normalizeName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String folded = TextNormalizer.normalizeFolded(raw);
        String stripped = NON_ALNUM.matcher(folded).replaceAll(" ");
        return TextNormalizer.normalizeSpaces(stripped);
    }

    private static List<String> tokenize(String normalized) {
        if (normalized.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(normalized.split(" ")).filter(token -> !token.isEmpty()).toList();
    }

    private record ScoreProfile(double nameWeight, double minName, double minCombined) {}

    private record ScoredCandidate(
            OpenPoiCandidate candidate,
            double combinedScore,
            double nameScore,
            double distanceMeters) {

        OpenPoiMatch toMatch() {
            OsmCategoryMapping mapping = resolveCategory(candidate.tags());
            return new OpenPoiMatch(
                    candidate,
                    combinedScore,
                    distanceMeters,
                    mapping.category(),
                    mapping.subcategory(),
                    candidate.cityName(),
                    null,
                    candidate.openingHoursRaw());
        }
    }
}
