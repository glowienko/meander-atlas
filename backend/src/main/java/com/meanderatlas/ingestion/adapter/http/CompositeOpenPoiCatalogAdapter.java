package com.meanderatlas.ingestion.adapter.http;

import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.MalformedResponseException;
import com.meanderatlas.ingestion.adapter.http.OpenDataHttp.OpenDataResponseException;
import com.meanderatlas.ingestion.application.EnrichmentProperties;
import com.meanderatlas.ingestion.domain.TextNormalizer;
import com.meanderatlas.ingestion.domain.TitleCoordinateParser;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.EnrichmentProvider;
import com.meanderatlas.ingestion.domain.enrichment.OpenPoiMatcher;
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
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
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
            List<AnchoredEnrichmentTarget> targets) {
        Map<Boolean, List<AnchoredEnrichmentTarget>> byCoordinateOnlyName =
                targets.stream()
                        .collect(
                                Collectors.partitioningBy(target ->
                                        TitleCoordinateParser.parse(target.canonicalName())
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
            List<AnchoredEnrichmentTarget> batch) {
        List<OpenPoiCandidate> overpassCandidates;
        try {
            overpassCandidates = overpassPoiClient.fetchBatch(batch);
        } catch (OpenDataHttp.RateLimitedException ex) {
            EnrichmentLookupOutcome rateLimited =
                    new EnrichmentLookupOutcome.RateLimited(ex.provider(), ex.retryAfter());
            LOG.info("Overpass batch deferred for {} request budget", ex.provider().label());
            return batch.stream().map(target -> Map.entry(target.placeId(), rateLimited));
        } catch (RestClientException | OpenDataResponseException ex) {
            boolean providerDown = isProviderUnavailable(ex);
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
            if (geoapifyEnabled) {
                LOG.warn(
                        "Overpass batch failed for {} targets ({}); trying Geoapify",
                        batch.size(),
                        whenUnavailable);
                return batch.stream()
                        .map(target ->
                                Map.entry(
                                        target.placeId(),
                                        resolveViaGeoapify(target, whenUnmatched)));
            }
            LOG.warn(
                    "Overpass batch failed for {} targets ({}); trying Photon",
                    batch.size(),
                    whenUnavailable);
            return batch.stream()
                    .map(target ->
                            Map.entry(target.placeId(), resolveViaPhoton(target, whenUnmatched)));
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
            AnchoredEnrichmentTarget target, EnrichmentLookupOutcome whenUnmatched) {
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
            AnchoredEnrichmentTarget target, EnrichmentLookupOutcome whenUnavailable) {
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
        } catch (OpenDataHttp.RateLimitedException ex) {
            LOG.info("Enrichment lookup deferred for {} request budget", ex.provider().label());
            return resolveViaPhoton(
                    target,
                    new EnrichmentLookupOutcome.RateLimited(ex.provider(), ex.retryAfter()));
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                return resolveViaPhoton(
                        target,
                        new EnrichmentLookupOutcome.RateLimited(EnrichmentProvider.GEOAPIFY));
            }
            if (isAuthFailure(ex)) {
                LOG.warn(
                        "Geoapify rejected the configured API key (HTTP {}); trying Photon",
                        ex.getStatusCode().value());
                return resolveViaPhoton(target, whenUnavailable);
            }
            return geoapifyUnavailable(target, ex, whenUnavailable);
        } catch (RestClientException | OpenDataResponseException ex) {
            return geoapifyUnavailable(target, ex, whenUnavailable);
        }
    }

    private static boolean isAuthFailure(HttpClientErrorException ex) {
        int status = ex.getStatusCode().value();
        return status == HttpStatus.UNAUTHORIZED.value() || status == HttpStatus.FORBIDDEN.value();
    }

    private EnrichmentLookupOutcome geoapifyUnavailable(
            AnchoredEnrichmentTarget target,
            RuntimeException ex,
            EnrichmentLookupOutcome whenUnavailable) {
        LOG.warn("Enrichment lookup failed: {}", describe("geoapify", ex));
        return resolveViaPhoton(target, whenUnavailable);
    }

    private EnrichmentLookupOutcome resolveByReverse(AnchoredEnrichmentTarget target) {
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
        } catch (OpenDataHttp.RateLimitedException ex) {
            LOG.info("Enrichment lookup deferred for {} request budget", ex.provider().label());
            return new EnrichmentLookupOutcome.RateLimited(ex.provider(), ex.retryAfter());
        } catch (HttpServerErrorException
                | ResourceAccessException
                | MalformedResponseException ex) {
            LOG.warn("Enrichment lookup failed: {}", describe(source, ex));
            return providerUnavailable(provider);
        } catch (HttpClientErrorException ex) {
            int status = ex.getStatusCode().value();
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                return new EnrichmentLookupOutcome.RateLimited(provider);
            }
            if (OpenDataHttp.isEndpointClientFailure(status)) {
                return providerUnavailable(provider);
            }
            String error = describe(source, ex);
            LOG.warn("Enrichment lookup failed: {}", error);
            return new EnrichmentLookupOutcome.TransientFailure(error);
        } catch (RestClientException | OpenDataResponseException ex) {
            String error = describe(source, ex);
            LOG.warn("Enrichment lookup failed: {}", error);
            return new EnrichmentLookupOutcome.TransientFailure(error);
        }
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

    private static boolean isProviderUnavailable(RuntimeException ex) {
        if (ex instanceof HttpClientErrorException clientError) {
            return OpenDataHttp.isEndpointClientFailure(clientError.getStatusCode().value());
        }
        return ex instanceof MalformedResponseException
                || ex instanceof ResourceAccessException
                || ex instanceof HttpServerErrorException;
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
        } catch (RestClientException | OpenDataResponseException ex) {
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
