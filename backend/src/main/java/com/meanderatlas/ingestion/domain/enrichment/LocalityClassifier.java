package com.meanderatlas.ingestion.domain.enrichment;

import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.OpenPoiCandidate;
import java.util.Locale;
import java.util.Set;

final class LocalityClassifier {

    private static final Set<String> LOCALITY_VALUES =
            Set.of(
                    "city",
                    "town",
                    "village",
                    "hamlet",
                    "locality",
                    "suburb",
                    "neighbourhood",
                    "borough",
                    "quarter");

    private LocalityClassifier() {}

    static boolean isLocality(OpenPoiCandidate candidate) {
        String place = candidate.tags().get("place");
        return place != null && LOCALITY_VALUES.contains(place.trim().toLowerCase(Locale.ROOT));
    }
}
