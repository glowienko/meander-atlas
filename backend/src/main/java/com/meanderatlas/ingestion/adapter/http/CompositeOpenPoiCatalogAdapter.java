package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.atlas.PlaceEnrichmentTargetView;
import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.RateLimitedException;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiMatcher;
import com.meanderatlas.shared.CoordinateTextParser;
import com.meanderatlas.shared.PlaceId;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class CompositeOpenPoiCatalogAdapter implements OpenPoiCatalogPort {

    private static final Logger LOG = LoggerFactory.getLogger(CompositeOpenPoiCatalogAdapter.class);
    private static final Set<String> PHOTO_TAG_KEYS =
            Set.of("wikimedia_commons", "wikipedia", "wikidata", "image");
    private static final int OUTAGE_MISS_COOLDOWN_MULTIPLIER = 6;

    private final OverpassPoiClient overpassPoiClient;
    private final PhotonPoiClient photonPoiClient;
    private final GeoapifyPoiClient geoapifyPoiClient;
    private final WikimediaPhotoClient wikimediaPhotoClient;
    private final EnrichmentProperties properties;
    private final Clock clock;
    private final boolean geoapifyEnabled;

    CompositeOpenPoiCatalogAdapter(
            OverpassPoiClient overpassPoiClient,
            PhotonPoiClient photonPoiClient,
            GeoapifyPoiClient geoapifyPoiClient,
            WikimediaPhotoClient wikimediaPhotoClient,
            EnrichmentProperties properties,
            Clock clock) {
        this.overpassPoiClient = overpassPoiClient;
        this.photonPoiClient = photonPoiClient;
        this.geoapifyPoiClient = geoapifyPoiClient;
        this.wikimediaPhotoClient = wikimediaPhotoClient;
        this.properties = properties;
        this.clock = clock;
        this.geoapifyEnabled = !properties.geoapifyApiKey().isBlank();
    }

    @Override
    public Map<PlaceId, EnrichmentLookupOutcome> enrichAnchoredBatch(
            List<PlaceEnrichmentTargetView> targets) {
        Map<Boolean, List<PlaceEnrichmentTargetView>> byCoordinateOnlyName =
                targets.stream()
                        .collect(
                                Collectors.partitioningBy(target ->
                                        CoordinateTextParser.parse(target.canonicalName())
                                                .isPresent()));
        Stream<Map.Entry<PlaceId, EnrichmentLookupOutcome>> reverseEntries =
                byCoordinateOnlyName.getOrDefault(true, List.of()).stream()
                        .map(target -> Map.entry(target.placeId(), resolveByReverse(target)));
        Stream<Map.Entry<PlaceId, EnrichmentLookupOutcome>> namedEntries =
                overpassPoiClient
                        .partitionIntoBatches(byCoordinateOnlyName.getOrDefault(false, List.of()))
                        .stream()
                        .flatMap(this::enrichSpatialBatch);
        return Stream.concat(reverseEntries, namedEntries)
                .collect(
                        Collectors.toUnmodifiableMap(
                                Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
    }

    @Override
    public EnrichmentLookupOutcome resolveUnanchored(UnanchoredLookupTarget target) {
        return lookup(
                "photon-global",
                EnrichmentProvider.PHOTON,
                () ->
                        OpenPoiMatcher.matchUnanchored(
                                        target, photonPoiClient.search(target.rawTitle(), null))
                                .map(match -> matched(match, null, false))
                                .orElseGet(() ->
                                        new EnrichmentLookupOutcome.NoMatch(
                                                "No confident global match in Photon")));
    }

    private Stream<Map.Entry<PlaceId, EnrichmentLookupOutcome>> enrichSpatialBatch(
            List<PlaceEnrichmentTargetView> batch) {
        List<OpenPoiCandidate> overpassCandidates;
        try {
            overpassCandidates = overpassPoiClient.fetchBatch(batch);
        } catch (OpenDataHttp.RateLimitedException ex) {
            EnrichmentLookupOutcome rateLimited =
                    new EnrichmentLookupOutcome.RateLimited(ex.provider(), ex.retryAfter());
            LOG.info("Overpass batch deferred for {} request budget", ex.provider().label());
            return batch.stream().map(target -> Map.entry(target.placeId(), rateLimited));
        } catch (RestClientException | OpenDataResponseException ex) {
            boolean providerDown = OpenDataHttp.isProviderUnavailable(ex);
            EnrichmentLookupOutcome whenUnavailable =
                    providerDown
                            ? providerUnavailable(EnrichmentProvider.OVERPASS)
                            : new EnrichmentLookupOutcome.TransientFailure(
                                    describe("overpass", ex));
            EnrichmentLookupOutcome whenUnmatched =
                    providerDown
                            ? providerUnavailable(
                                    EnrichmentProvider.OVERPASS, OUTAGE_MISS_COOLDOWN_MULTIPLIER)
                            : whenUnavailable;
            LOG.warn(
                    "Overpass batch failed for {} targets ({}); trying {}",
                    batch.size(),
                    whenUnavailable,
                    geoapifyEnabled ? "Geoapify" : "Photon");
            return fallbackOutcomes(batch, whenUnmatched).entrySet().stream();
        }
        return batch.stream()
                .map(target ->
                        Map.entry(
                                target.placeId(),
                                OpenPoiMatcher.matchAnchored(target, overpassCandidates)
                                        .map(match -> matched(match, target.photoUrl(), true))
                                        .orElseGet(() ->
                                                resolveViaPhoton(
                                                        target,
                                                        new EnrichmentLookupOutcome.NoMatch(
                                                                "No confident match in Overpass or Photon")))));
    }

    private EnrichmentLookupOutcome resolveViaPhoton(
            PlaceEnrichmentTargetView target, EnrichmentLookupOutcome whenUnmatched) {
        return lookup(
                "photon-anchored",
                EnrichmentProvider.PHOTON,
                () ->
                        OpenPoiMatcher.matchAnchored(
                                        target,
                                        photonPoiClient.search(
                                                target.canonicalName(), target.coordinates()))
                                .map(match -> matched(match, target.photoUrl(), false))
                                .orElse(whenUnmatched));
    }

    private EnrichmentLookupOutcome resolveViaGeoapify(
            PlaceEnrichmentTargetView target, EnrichmentLookupOutcome whenUnavailable) {
        if (OpenPoiMatcher.isGenericPlaceholder(target.canonicalName())) {
            return whenUnavailable;
        }
        try {
            return OpenPoiMatcher.matchAnchored(
                            target,
                            geoapifyPoiClient.search(
                                    target.canonicalName(),
                                    target.coordinates(),
                                    OpenPoiMatcher.providerRadiusMeters(target)))
                    .map(match -> matched(match, target.photoUrl(), false))
                    .orElseGet(() -> resolveViaPhoton(target, whenUnavailable));
        } catch (RestClientException | OpenDataResponseException | RateLimitedException ex) {
            return resolveGeoapifyFailure(target, ex, whenUnavailable);
        }
    }

    private EnrichmentLookupOutcome resolveGeoapifyFailure(
            PlaceEnrichmentTargetView target,
            RuntimeException ex,
            EnrichmentLookupOutcome whenUnavailable) {
        if (ex instanceof HttpClientErrorException clientError && isAuthFailure(clientError)) {
            LOG.warn(
                    "Geoapify rejected the configured API key (HTTP {}); trying Photon",
                    clientError.getStatusCode().value());
            return resolveViaPhoton(target, whenUnavailable);
        }
        EnrichmentLookupOutcome failure =
                classifyFailure("geoapify", EnrichmentProvider.GEOAPIFY, ex);
        return resolveViaPhoton(
                target,
                failure instanceof EnrichmentLookupOutcome.RateLimited ? failure : whenUnavailable);
    }

    private static boolean isAuthFailure(HttpClientErrorException ex) {
        int status = ex.getStatusCode().value();
        return status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value();
    }

    private Map<PlaceId, EnrichmentLookupOutcome> fallbackOutcomes(
            List<PlaceEnrichmentTargetView> batch, EnrichmentLookupOutcome whenUnmatched) {
        Stream.Builder<Map.Entry<PlaceId, EnrichmentLookupOutcome>> entries = Stream.builder();
        Optional<EnrichmentLookupOutcome> photonOutage = Optional.empty();
        for (PlaceEnrichmentTargetView target : batch) {
            EnrichmentLookupOutcome outcome =
                    photonOutage.orElseGet(() ->
                            geoapifyEnabled
                                    ? resolveViaGeoapify(target, whenUnmatched)
                                    : resolveViaPhoton(target, whenUnmatched));
            if (outcome instanceof EnrichmentLookupOutcome.Unavailable unavailable
                    && unavailable.provider() == EnrichmentProvider.PHOTON) {
                photonOutage = Optional.of(unavailable);
            }
            entries.add(Map.entry(target.placeId(), outcome));
        }
        return entries.build()
                .collect(
                        Collectors.toUnmodifiableMap(
                                Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
    }

    private EnrichmentLookupOutcome resolveByReverse(PlaceEnrichmentTargetView target) {
        return lookup(
                "photon-reverse",
                EnrichmentProvider.PHOTON,
                () ->
                        OpenPoiMatcher.matchReverseGeocoded(
                                        target.coordinates(),
                                        photonPoiClient.reverse(target.coordinates()))
                                .map(match -> matched(match, target.photoUrl(), false))
                                .orElseGet(() ->
                                        new EnrichmentLookupOutcome.NoMatch(
                                                "No reverse-geocoded place near coordinates")));
    }

    private EnrichmentLookupOutcome lookup(
            String source, EnrichmentProvider provider, Supplier<EnrichmentLookupOutcome> action) {
        try {
            return action.get();
        } catch (RestClientException | OpenDataResponseException | RateLimitedException ex) {
            return classifyFailure(source, provider, ex);
        }
    }

    private EnrichmentLookupOutcome classifyFailure(
            String source, EnrichmentProvider provider, RuntimeException ex) {
        if (ex instanceof RateLimitedException rateLimited) {
            LOG.info(
                    "Enrichment lookup deferred for {} request budget",
                    rateLimited.provider().label());
            return new EnrichmentLookupOutcome.RateLimited(
                    rateLimited.provider(), rateLimited.retryAfter());
        }
        String error = describe(source, ex);
        LOG.warn("Enrichment lookup failed: {}", error);
        return OpenDataHttp.isProviderUnavailable(ex)
                ? providerUnavailable(provider)
                : new EnrichmentLookupOutcome.TransientFailure(error);
    }

    private EnrichmentLookupOutcome providerUnavailable(EnrichmentProvider provider) {
        return providerUnavailable(provider, 1);
    }

    private EnrichmentLookupOutcome providerUnavailable(
            EnrichmentProvider provider, int cooldownMultiplier) {
        return new EnrichmentLookupOutcome.Unavailable(
                provider,
                clock.instant()
                        .plusSeconds(
                                Math.max(1L, properties.providerCooldownSeconds())
                                        * cooldownMultiplier));
    }

    private EnrichmentLookupOutcome matched(
            OpenPoiMatch match, @Nullable String existingPhotoUrl, boolean allowGeosearch) {
        return new EnrichmentLookupOutcome.Matched(
                attachPhotoIfEligible(match, existingPhotoUrl, allowGeosearch));
    }

    private OpenPoiMatch attachPhotoIfEligible(
            OpenPoiMatch match, @Nullable String existingPhotoUrl, boolean allowGeosearch) {
        if (existingPhotoUrl != null && !existingPhotoUrl.isBlank()) {
            return match;
        }
        Map<String, String> tags = match.candidate().tags();
        boolean hasPhotoTags = tags.keySet().stream().anyMatch(PHOTO_TAG_KEYS::contains);
        if (!hasPhotoTags && !allowGeosearch) {
            return match;
        }
        try {
            String photoUrl = hasPhotoTags ? wikimediaPhotoClient.resolve(tags).photoUrl() : null;
            if (photoUrl == null && allowGeosearch) {
                photoUrl =
                        wikimediaPhotoClient
                                .resolveByGeosearch(
                                        geosearchNames(match.candidate()),
                                        match.candidate().coordinates())
                                .photoUrl();
            }
            return Optional.ofNullable(photoUrl).map(match::withPhotoUrl).orElse(match);
        } catch (RestClientException | OpenDataResponseException | RateLimitedException ex) {
            LOG.warn("Keeping match without photo ({})", describe("wikimedia", ex));
            return match;
        }
    }

    private static List<String> geosearchNames(OpenPoiCandidate candidate) {
        Map<String, String> tags = candidate.tags();
        return Stream.of(candidate.name(), tags.get("name:en"), tags.get("int_name"))
                .map(TextNormalizer::trimToNull)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private static String describe(String source, RuntimeException ex) {
        if (ex instanceof RestClientResponseException responseException) {
            return source
                    + ": HTTP "
                    + responseException.getStatusCode().value()
                    + " "
                    + responseException.getStatusText();
        }
        return source
                + ": "
                + Objects.requireNonNullElse(ex.getMessage(), ex.getClass().getSimpleName());
    }
}
