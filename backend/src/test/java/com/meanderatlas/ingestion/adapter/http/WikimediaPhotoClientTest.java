package com.meanderatlas.ingestion.adapter.http;

import static com.meanderatlas.ingestion.OpenCatalogTestData.BARBAKAN_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.EMPTY_GEOSEARCH;
import static com.meanderatlas.ingestion.OpenCatalogTestData.USER_AGENT;
import static com.meanderatlas.ingestion.OpenCatalogTestData.WAWEL_THUMB_URL;
import static com.meanderatlas.ingestion.OpenCatalogTestData.commonsThumbResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geosearchHit;
import static com.meanderatlas.ingestion.OpenCatalogTestData.geosearchResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.pageImagesResponse;
import static com.meanderatlas.ingestion.OpenCatalogTestData.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.meanderatlas.ingestion.domain.enrichment.OpenPoiCatalogPort.PhotoLookupResult;
import com.meanderatlas.shared.GeoPoint;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

class WikimediaPhotoClientTest {

    @Test
    void resolvesCommonsWikipediaWikidataAndSafeImageRejectsExternalUrlsAndPropagatesHttpErrors() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WikimediaPhotoClient client = new WikimediaPhotoClient(builder, properties());

        server.expect(
                        requestTo(
                                "https://commons.example/w/api.php?action=query&titles=File:Wawel.jpg&prop=imageinfo&iiprop=url&iiurlwidth=640&format=json&formatversion=2"))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andRespond(
                        withSuccess(
                                commonsThumbResponse(WAWEL_THUMB_URL), MediaType.APPLICATION_JSON));

        PhotoLookupResult commons = client.resolve(Map.of("wikimedia_commons", "File:Wawel.jpg"));
        server.verify();
        server.reset();
        assertThat(commons.photoUrl()).isEqualTo(WAWEL_THUMB_URL);
        assertThat(commons.source()).isEqualTo("wikimedia_commons");

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/api/rest_v1/page/summary/Wawel_Castle"))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andRespond(
                        withSuccess(
                                """
                                {
                                  "thumbnail": { "source": "https://upload.wikimedia.org/wikipedia/commons/thumb/w/WikiWawel.jpg" }
                                }
                                """,
                                MediaType.APPLICATION_JSON));

        PhotoLookupResult wikipedia = client.resolve(Map.of("wikipedia", "en:Wawel Castle"));
        server.verify();
        server.reset();
        assertThat(wikipedia.photoUrl())
                .isEqualTo("https://upload.wikimedia.org/wikipedia/commons/thumb/w/WikiWawel.jpg");
        assertThat(wikipedia.source()).isEqualTo("wikipedia");

        server.expect(
                        requestTo(
                                "https://wikidata.example/w/api.php?action=wbgetentities&ids=Q12345&props=claims&format=json"))
                .andRespond(
                        withSuccess(
                                """
                                {
                                  "entities": {
                                    "Q12345": {
                                      "claims": {
                                        "P18": [
                                          { "mainsnak": { "datavalue": { "value": "Castle_P18.jpg" } } }
                                        ]
                                      }
                                    }
                                  }
                                }
                                """,
                                MediaType.APPLICATION_JSON));
        server.expect(
                        requestTo(
                                "https://commons.example/w/api.php?action=query&titles=File:Castle_P18.jpg&prop=imageinfo&iiprop=url&iiurlwidth=640&format=json&formatversion=2"))
                .andRespond(
                        withSuccess(
                                """
                                {
                                  "query": {
                                    "pages": {
                                      "42": {
                                        "imageinfo": [
                                          { "url": "https://upload.wikimedia.org/wikipedia/commons/c/Castle_P18.jpg" }
                                        ]
                                      }
                                    }
                                  }
                                }
                                """,
                                MediaType.APPLICATION_JSON));

        PhotoLookupResult wikidata = client.resolve(Map.of("wikidata", "Q12345"));
        server.verify();
        server.reset();
        assertThat(wikidata.photoUrl())
                .isEqualTo("https://upload.wikimedia.org/wikipedia/commons/c/Castle_P18.jpg");
        assertThat(wikidata.source()).isEqualTo("wikidata");

        PhotoLookupResult safeImage =
                client.resolve(
                        Map.of(
                                "image",
                                "https://upload.wikimedia.org/wikipedia/commons/a/Safe.jpg"));
        assertThat(safeImage.photoUrl())
                .isEqualTo("https://upload.wikimedia.org/wikipedia/commons/a/Safe.jpg");

        PhotoLookupResult rejectedExternal =
                client.resolve(Map.of("image", "https://evil.example.com/photo.jpg"));
        assertThat(rejectedExternal.photoUrl()).isNull();

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/api/rest_v1/page/summary/Missing_Page"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> client.resolve(Map.of("wikipedia", "en:Missing Page")))
                .isInstanceOf(HttpClientErrorException.NotFound.class);

        server.verify();
    }

    @Test
    void resolvesThumbnailViaWikipediaGeosearchWhenNearbyPageMatchesTitle() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        WikimediaPhotoClient client = new WikimediaPhotoClient(builder, properties());
        GeoPoint barbakanCoords = new GeoPoint(50.0654, 19.9416);

        assertThat(
                        WikimediaPhotoClient.resolveWikipediaActionApiUrl(
                                "https://{lang}.wikipedia.org/api/rest_v1", "en"))
                .isEqualTo("https://en.wikipedia.org/w/api.php");
        assertThat(
                        WikimediaPhotoClient.resolveWikipediaActionApiUrl(
                                "http://127.0.0.1:8080/wiki/{lang}/", "en"))
                .isEqualTo("http://127.0.0.1:8080/wiki/en/w/api.php");
        assertThat(client.resolveByGeosearch(List.of("   "), barbakanCoords).photoUrl()).isNull();

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andRespond(
                        withSuccess(
                                geosearchResponse(
                                        geosearchHit(101, "Main Square, Kraków", 180.0),
                                        geosearchHit(202, "Kraków Barbican", 12.0)),
                                MediaType.APPLICATION_JSON));
        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&pageids=202&prop=pageimages&pithumbsize=800&format=json&formatversion=2"))
                .andExpect(header(HttpHeaders.USER_AGENT, USER_AGENT))
                .andRespond(
                        withSuccess(
                                pageImagesResponse(202, BARBAKAN_THUMB_URL),
                                MediaType.APPLICATION_JSON));

        PhotoLookupResult resolved =
                client.resolveByGeosearch(List.of("Barbakan", "Kraków Barbican"), barbakanCoords);
        server.verify();
        server.reset();
        assertThat(resolved.photoUrl()).isEqualTo(BARBAKAN_THUMB_URL);
        assertThat(resolved.source()).isEqualTo("wikipedia_geosearch");

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(
                        withSuccess(
                                geosearchResponse(geosearchHit(101, "Main Square, Kraków", 40.0)),
                                MediaType.APPLICATION_JSON));
        assertThat(client.resolveByGeosearch(List.of("Cafe Camelot"), barbakanCoords).photoUrl())
                .isNull();
        server.verify();
        server.reset();

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(
                        withSuccess(
                                geosearchResponse(geosearchHit(202, "Kraków Barbican", 140.0)),
                                MediaType.APPLICATION_JSON));
        assertThat(client.resolveByGeosearch(List.of("Kraków Barbican"), barbakanCoords).photoUrl())
                .isNull();
        server.verify();
        server.reset();

        server.expect(
                        requestTo(
                                "https://en.wikipedia.example/w/api.php?action=query&list=geosearch&gscoord=50.065400%7C19.941600&gsradius=250&gslimit=3&format=json"))
                .andRespond(withSuccess(EMPTY_GEOSEARCH, MediaType.APPLICATION_JSON));
        assertThat(client.resolveByGeosearch(List.of("Barbakan"), barbakanCoords).photoUrl())
                .isNull();
        server.verify();
    }

    @Test
    void rejectsAmbiguousOrGenericGeosearchTitleMatchesAndAcceptsConfidentLandmarks() {
        assertThat(
                        WikimediaPhotoClient.confidentTitleMatchScore(
                                "Wawel Royal Castle", "Wawel Castle"))
                .isPresent();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Colosseum", "Colosseum"))
                .isPresent();

        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Park", "Park Krakowski"))
                .isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Park", "Park")).isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Cafe", "Cafe Camelot")).isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Church", "Church of St. Mary"))
                .isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Wawel", "Wawel Dragon"))
                .isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Kraków", "Main Square, Kraków"))
                .isEmpty();
        assertThat(
                        WikimediaPhotoClient.confidentTitleMatchScore(
                                "St. Mary's Basilica", "St. Mary's Church"))
                .isEmpty();
        assertThat(WikimediaPhotoClient.confidentTitleMatchScore("Old Church", "Old Church Square"))
                .isEmpty();
    }
}
