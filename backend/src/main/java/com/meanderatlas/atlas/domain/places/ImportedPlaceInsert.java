package com.meanderatlas.atlas.domain.places;

import com.meanderatlas.shared.DerivedRole;

public record ImportedPlaceInsert(
        String canonicalName,
        PlaceOrigin origin,
        ExternalPlaceIds externalIds,
        PlaceClassificationData classification,
        DerivedRole derivedRole) {}
