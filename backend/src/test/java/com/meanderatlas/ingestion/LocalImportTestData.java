package com.meanderatlas.ingestion;

final class LocalImportTestData {

    private LocalImportTestData() {}

    static String nearbyTriageReviewsGeoJson() {
        return """
        {
          "type": "FeatureCollection",
          "features": [
            {
              "type": "Feature",
              "geometry": {
                "type": "Point",
                "coordinates": [19.935412, 50.054230]
              },
              "properties": {
                "date": "2026-07-01T10:00:00Z",
                "google_maps_url": "http://maps.google.com/?cid=536870920",
                "review_text_published": "Closer visited spot",
                "location": { "name": "Closer Visited Spot", "country_code": "PL" }
              }
            }
          ]
        }
        """;
    }

    static String coordlessReviewsGeoJson() {
        return """
        {
          "type": "FeatureCollection",
          "features": [
            {
              "type": "Feature",
              "geometry": null,
              "properties": {
                "date": "2026-07-01T10:00:00Z",
                "google_maps_url": "http://maps.google.com/?cid=536870930",
                "review_text_published": "Coordless CID review",
                "location": { "name": "Shared Castle" }
              }
            },
            {
              "type": "Feature",
              "geometry": null,
              "properties": {
                "date": "2026-07-02T10:00:00Z",
                "review_text_published": "Coordless unresolved review",
                "location": { "name": "Unresolved Spot" }
              }
            }
          ]
        }
        """;
    }
}
