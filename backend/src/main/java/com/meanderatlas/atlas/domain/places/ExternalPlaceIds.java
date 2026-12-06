package com.meanderatlas.atlas.domain.places;

import org.jspecify.annotations.Nullable;

public record ExternalPlaceIds(@Nullable String googlePlaceId, @Nullable Long googleCid) {}
