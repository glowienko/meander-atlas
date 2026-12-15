package com.meanderatlas.ingestion;

import static com.meanderatlas.ingestion.LocalImportE2eSupport.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.PostgisContainer;
import com.meanderatlas.atlas.AtlasPlaceView;
import com.meanderatlas.atlas.adapter.web.dto.AtlasStatsView;
import com.meanderatlas.atlas.adapter.web.dto.BoundarySeedResultView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListEntryRequest;
import com.meanderatlas.atlas.adapter.web.dto.PlaceListsStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceNoteStateView;
import com.meanderatlas.atlas.adapter.web.dto.PlaceVisitStateView;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceListsRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceNoteRequest;
import com.meanderatlas.atlas.adapter.web.dto.UpdatePlaceVisitStatusRequest;
import com.meanderatlas.atlas.domain.boundaries.BoundaryTestData;
import com.meanderatlas.atlas.domain.places.ExternalPlaceIds;
import com.meanderatlas.atlas.domain.places.ImportedPlaceInsert;
import com.meanderatlas.atlas.domain.places.PlaceClassificationData;
import com.meanderatlas.atlas.domain.places.PlaceImportRepository;
import com.meanderatlas.atlas.domain.places.PlaceOrigin;
import com.meanderatlas.ingestion.domain.FixtureArchiveSupport;
import com.meanderatlas.ingestion.domain.TakeoutTestData;
import com.meanderatlas.ingestion.domain.TakeoutTestData.SavedPlaceFixture;
import com.meanderatlas.ingestion.domain.takeout.CanonicalListName;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.ListKind;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.UserId;
import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LocalImportTakeoutE2eTest extends LocalImportE2eSupport implements PostgisContainer {

    @TempDir static Path tempRoot;

    @LocalServerPort private int port;

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @Autowired private PlaceImportRepository placeImportRepository;

    @DynamicPropertySource
    static void registerImportProperties(DynamicPropertyRegistry registry) {
        LocalImportE2eSupport.registerImportProperties(registry, tempRoot);
    }

    @BeforeEach
    @AfterEach
    void cleanupState() throws IOException {
        LocalImportE2eSupport.cleanupState(jdbc, tempRoot);
    }

    @Test
    void importsSyntheticTakeoutCrossMatchesCidQueuesUnresolvedCsvAndRespectsPrecedence()
            throws IOException {
        stagePersonalSyntheticTakeout();
        RestClient client = LocalImportE2eSupport.client(port);

        ImportStatusView initialStatus =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(initialStatus).isNotNull();
        assertThat(initialStatus.pendingResolutionCount()).isZero();
        assertThat(initialStatus.completedBatches()).isZero();
        assertThat(initialStatus.accounts()).isEmpty();
        assertThat(initialStatus.lastImportedAt()).isNull();

        seedSyntheticPolandBoundary(client);
        verifyPersonalInitialImport(client);
        verifyImportStatusEndpoint(client);
        verifyManualPrecedenceOnForceReimport(client);
    }

    @Test
    void upgradesUncategorizedPlaceCategoryViaCsvCidMatchAndHandlesMissingAccount()
            throws IOException {
        Path upgradeDir = tempRoot.resolve("imports/upgrade");
        Files.createDirectories(upgradeDir);
        Files.writeString(
                upgradeDir.resolve("Saved Places.json"),
                TakeoutTestData.savedPlaceGeoJson(
                        "Old Brick Building", 19.94, 50.06, 536870945L, "   "),
                StandardCharsets.UTF_8);
        Files.writeString(
                upgradeDir.resolve("Want to go.csv"),
                TakeoutTestData.savedCsv(
                        "Old Brick Building,Great history museum,"
                                + "https://www.google.com/maps/place/Old+Brick+Building/data=!4m2!3m1!1s0x10000021:0x20000021,history,"),
                StandardCharsets.UTF_8);

        RestClient client = LocalImportE2eSupport.client(port);
        LocalImportSummaryView emptySummary =
                client.post()
                        .uri("/api/v1/imports/local?googleAccount=nonexistent")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(emptySummary).isNotNull();
        assertThat(emptySummary.accounts()).isEmpty();

        LocalImportSummaryView upgradeSummary =
                client.post()
                        .uri("/api/v1/imports/local?googleAccount=upgrade")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(upgradeSummary).isNotNull();
        assertThat(upgradeSummary.totalPlacesCreated()).isEqualTo(1);
        assertThat(upgradeSummary.totalCsvCidMatched()).isEqualTo(1);

        assertSingleCategory(fetchAllPlaces(client), PlaceCategory.MUSEUM, "museum");
    }

    @Test
    void crossMatchesAcrossAccountsHandlesCoordlessReviewsAndRejectsGoogleTempWithoutExpiry()
            throws IOException {
        Path accountADir = tempRoot.resolve("imports/account-a");
        Path accountBDir = tempRoot.resolve("imports/account-b");
        Files.createDirectories(accountADir);
        Files.createDirectories(accountBDir);

        Files.writeString(
                accountADir.resolve("Want to go.csv"),
                TakeoutTestData.savedCsv(
                        "Shared Castle,Great view,"
                                + "https://www.google.com/maps/place/Shared+Castle/data=!4m2!3m1!1s0x1:0x20000012,castle,"),
                StandardCharsets.UTF_8);
        Files.writeString(
                accountADir.resolve("Reviews.json"),
                LocalImportTestData.coordlessReviewsGeoJson(),
                StandardCharsets.UTF_8);
        Files.writeString(
                accountBDir.resolve("Saved Places.json"),
                TakeoutTestData.savedPlaceGeoJson(
                        "Shared Castle", 19.9354, 50.0540, 536870930L, "PL"),
                StandardCharsets.UTF_8);

        RestClient client = LocalImportE2eSupport.client(port);
        LocalImportSummaryView summary =
                client.post()
                        .uri("/api/v1/imports/local")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(summary).isNotNull();
        assertThat(summary.totalPlacesCreated()).isEqualTo(1);
        assertThat(summary.totalPlacesMerged()).isEqualTo(1);
        assertThat(summary.totalCsvCidMatched()).isEqualTo(1);
        assertThat(summary.totalQueuedResolutionJobs()).isEqualTo(1);

        List<AtlasPlaceView> places = fetchAllPlaces(client);
        assertThat(places).hasSize(1);
        AtlasPlaceView shared = places.getFirst();
        assertThat(shared.visitStatus()).isEqualTo(VisitStatus.VISITED);
        assertThat(shared.visitSource()).isEqualTo(VisitSource.REVIEW);
        assertThat(shared.memberships()).hasSize(3);

        Integer pendingJobs =
                jdbc.queryForObject(
                        "SELECT COUNT(*)::int FROM resolution_jobs WHERE place_id IS NULL AND job_type = 'COORDINATE_LOOKUP'",
                        Map.of(),
                        Integer.class);
        assertThat(pendingJobs).isEqualTo(1);

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        placeImportRepository.insertImportedPlace(
                                new UserId(USER_ID),
                                new ImportedPlaceInsert(
                                        "Ephemeral Place",
                                        new PlaceOrigin(
                                                new GeoPoint(50.0, 19.9),
                                                CoordSource.GOOGLE_TEMP,
                                                "PL",
                                                null),
                                        new ExternalPlaceIds(null, null),
                                        new PlaceClassificationData(
                                                PlaceCategory.LANDMARK,
                                                null,
                                                CategorySource.HEURISTIC),
                                        DerivedRole.BACKLOG)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unifiesSameNamedListsAcrossGoogleAccountFoldersIntoSingleBuckets() throws IOException {
        Path accountADir = tempRoot.resolve("imports/unify-account-a");
        Path accountBDir = tempRoot.resolve("imports/unify-account-b");
        Files.createDirectories(accountADir);
        Files.createDirectories(accountBDir);

        long sharedCid = 536871169L;
        long alphaCid = 536871170L;
        long betaCid = 536871171L;

        Files.writeString(
                accountADir.resolve("Saved Places.json"),
                TakeoutTestData.savedPlacesGeoJson(
                        List.of(
                                new SavedPlaceFixture(
                                        "Unified Shared Castle", 19.9354, 50.0540, sharedCid, "PL"),
                                new SavedPlaceFixture(
                                        "Unified Alpha Pierogi",
                                        19.9400,
                                        50.0600,
                                        alphaCid,
                                        "PL"))),
                StandardCharsets.UTF_8);
        Files.writeString(
                accountADir.resolve("Want to go.csv"),
                TakeoutTestData.savedCsv(
                        wantToGoRow("Unified Shared Castle", sharedCid),
                        wantToGoRow("Unified Alpha Pierogi", alphaCid)),
                StandardCharsets.UTF_8);
        Files.writeString(
                accountBDir.resolve("Saved Places.json"),
                TakeoutTestData.savedPlacesGeoJson(
                        List.of(
                                new SavedPlaceFixture(
                                        "Unified Shared Castle", 19.9354, 50.0540, sharedCid, "PL"),
                                new SavedPlaceFixture(
                                        "Unified Beta Ramen", 19.9300, 50.0500, betaCid, "PL"))),
                StandardCharsets.UTF_8);
        Files.writeString(
                accountBDir.resolve("Want to go.csv"),
                TakeoutTestData.savedCsv(
                        wantToGoRow("Unified Shared Castle", sharedCid),
                        wantToGoRow("Unified Beta Ramen", betaCid)),
                StandardCharsets.UTF_8);

        RestClient client = LocalImportE2eSupport.client(port);
        LocalImportSummaryView summary =
                client.post()
                        .uri("/api/v1/imports/local")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(summary).isNotNull();
        assertThat(summary.accounts())
                .extracting(AccountImportSummaryView::googleAccount)
                .containsExactly("unify-account-a", "unify-account-b");
        assertThat(summary.totalPlacesCreated()).isEqualTo(3);
        assertThat(summary.totalPlacesMerged()).isEqualTo(1);
        assertThat(summary.totalCsvCidMatched()).isEqualTo(4);

        assertThat(fetchAllPlaces(client)).hasSize(3);
        assertSingleListFacet(client, CanonicalListName.WANT_TO_GO, ListKind.WANT_TO_GO, 3);
        assertThat(storedListNames())
                .containsExactlyInAnyOrder(
                        CanonicalListName.WANT_TO_GO, CanonicalListName.IMPORTANT_PLACES);

        Integer duplicateMemberships =
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)::int
                        FROM (
                            SELECT place_id, list_name
                            FROM place_memberships
                            WHERE user_id = :userId
                            GROUP BY place_id, list_name
                            HAVING COUNT(*) > 1
                        ) duplicates
                        """,
                        Map.of("userId", USER_ID),
                        Integer.class);
        assertThat(duplicateMemberships).isZero();

        Integer wantToGoMemberships =
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)::int
                        FROM place_memberships
                        WHERE user_id = :userId
                          AND list_name = :listName
                        """,
                        Map.of("userId", USER_ID, "listName", CanonicalListName.WANT_TO_GO),
                        Integer.class);
        assertThat(wantToGoMemberships).isEqualTo(3);

        List<@Nullable String> batchAccounts =
                jdbc.queryForList(
                        """
                        SELECT google_account
                        FROM import_batches
                        WHERE user_id = :userId
                          AND status = 'COMPLETED'
                        ORDER BY google_account ASC
                        """,
                        Map.of("userId", USER_ID),
                        String.class);
        assertThat(batchAccounts).containsExactly("unify-account-a", "unify-account-b");
        List<@Nullable String> recordAccounts =
                jdbc.queryForList(
                        """
                        SELECT DISTINCT google_account
                        FROM import_records
                        WHERE user_id = :userId
                        ORDER BY google_account ASC
                        """,
                        Map.of("userId", USER_ID),
                        String.class);
        assertThat(recordAccounts).containsExactly("unify-account-a", "unify-account-b");

        UUID sharedPlaceId = findPlaceByName(fetchAllPlaces(client), "Unified Shared Castle").id();
        jdbc.update(
                """
                UPDATE place_memberships
                SET list_kind = 'STARRED'
                WHERE user_id = :userId
                  AND place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of(
                        "userId", USER_ID,
                        "placeId", sharedPlaceId,
                        "listName", CanonicalListName.WANT_TO_GO));

        LocalImportSummaryView forcedRun =
                client.post()
                        .uri("/api/v1/imports/local?force=true")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(forcedRun).isNotNull();
        assertSingleListFacet(client, CanonicalListName.WANT_TO_GO, ListKind.STARRED, 3);

        PlaceListsStateView downgraded =
                client.put()
                        .uri("/api/v1/atlas/places/{id}/lists", sharedPlaceId)
                        .body(
                                new UpdatePlaceListsRequest(
                                        List.of(
                                                new PlaceListEntryRequest(
                                                        CanonicalListName.WANT_TO_GO,
                                                        ListKind.CUSTOM))))
                        .retrieve()
                        .body(PlaceListsStateView.class);
        assertThat(downgraded).isNotNull();
        assertThat(membershipKind(sharedPlaceId, CanonicalListName.WANT_TO_GO)).isEqualTo("CUSTOM");

        LocalImportSummaryView reimportAfterDowngrade =
                client.post()
                        .uri("/api/v1/imports/local?force=true")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(reimportAfterDowngrade).isNotNull();
        assertThat(membershipKind(sharedPlaceId, CanonicalListName.WANT_TO_GO))
                .isEqualTo("WANT_TO_GO");
        assertSingleListFacet(client, CanonicalListName.WANT_TO_GO, ListKind.WANT_TO_GO, 3);
    }

    private List<@Nullable String> storedListNames() {
        return jdbc.queryForList(
                """
                SELECT DISTINCT list_name
                FROM place_memberships
                WHERE user_id = :userId
                ORDER BY list_name
                """,
                Map.of("userId", USER_ID),
                String.class);
    }

    private @Nullable String membershipKind(UUID placeId, String listName) {
        return jdbc.queryForObject(
                """
                SELECT list_kind
                FROM place_memberships
                WHERE user_id = :userId
                  AND place_id = :placeId
                  AND list_name = :listName
                """,
                Map.of("userId", USER_ID, "placeId", placeId, "listName", listName),
                String.class);
    }

    private static String wantToGoRow(String name, long cid) {
        String slug = name.replace(' ', '+');
        return name
                + ",note,https://www.google.com/maps/place/"
                + slug
                + "/data=!4m2!3m1!1s0x1:0x"
                + Long.toHexString(cid)
                + ",tag,";
    }

    private static void assertSingleListFacet(
            RestClient client, String listName, ListKind expectedKind, int expectedPlaces) {
        AtlasStatsView stats =
                client.get().uri("/api/v1/atlas/stats").retrieve().body(AtlasStatsView.class);
        assertThat(stats).isNotNull();
        assertThat(stats.lists())
                .filteredOn(facet -> facet.listName().equals(listName))
                .singleElement()
                .satisfies(facet -> {
                    assertThat(facet.listKind()).isEqualTo(expectedKind);
                    assertThat(facet.placeCount()).isEqualTo(expectedPlaces);
                });
    }

    private static void assertSingleCategory(
            List<AtlasPlaceView> places, PlaceCategory category, String subcategory) {
        assertThat(places).hasSize(1);
        assertThat(places.getFirst().category()).isEqualTo(category);
        assertThat(places.getFirst().subcategory()).isEqualTo(subcategory);
    }

    private void verifyPersonalInitialImport(RestClient client) {
        LocalImportSummaryView summary =
                client.post()
                        .uri("/api/v1/imports/local")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(summary).isNotNull();
        assertThat(summary.accounts()).hasSize(1);
        AccountImportSummaryView personal = summary.accounts().getFirst();
        assertThat(personal.googleAccount()).isEqualTo("personal");
        assertThat(personal.skipped()).isFalse();
        assertThat(personal.discoveredFiles()).isEqualTo(6);
        assertThat(personal.importRecordsCreated()).isEqualTo(42);
        assertThat(personal.placesCreated()).isEqualTo(5);
        assertThat(personal.placesMerged()).isEqualTo(2);
        assertThat(personal.csvCidMatched()).isEqualTo(5);
        assertThat(personal.queuedResolutionJobs()).isEqualTo(20);
        assertThat(personal.timelineMatchedVisited()).isEqualTo(5);
        assertThat(personal.timelineMarkedTriage()).isZero();
        assertThat(personal.timelineUnmatched()).isEqualTo(5);
        assertThat(personal.timelineSkippedVisits()).isZero();
        assertThat(storedListNames())
                .isSubsetOf(
                        CanonicalListName.IMPORTANT_PLACES,
                        CanonicalListName.WANT_TO_GO,
                        CanonicalListName.FAVORITES,
                        CanonicalListName.REVIEWS);
    }

    private void verifyImportStatusEndpoint(RestClient client) {
        ImportStatusView status =
                client.get().uri("/api/v1/imports/status").retrieve().body(ImportStatusView.class);
        assertThat(status).isNotNull();
        assertThat(status.pendingResolutionCount()).isEqualTo(20);
        assertThat(status.completedBatches()).isEqualTo(1);
        assertThat(status.accounts()).containsExactly("personal");
        assertThat(status.lastImportedAt()).isNotNull();

        Integer unlinkedJobs =
                jdbc.queryForObject(
                        "SELECT COUNT(*)::int FROM resolution_jobs WHERE place_id IS NULL",
                        Map.of(),
                        Integer.class);
        assertThat(unlinkedJobs).isEqualTo(20);
    }

    private static void verifyManualPrecedenceOnForceReimport(RestClient client) {
        List<AtlasPlaceView> places = fetchAllPlaces(client);
        assertThat(places).hasSize(5);

        AtlasPlaceView wawel = findPlaceByName(places, "Wawel Royal Castle");
        assertThat(wawel.visitStatus()).isEqualTo(VisitStatus.VISITED);
        assertThat(wawel.visitSource()).isEqualTo(VisitSource.REVIEW);
        assertThat(wawel.countryCode()).isEqualTo("PL");
        assertThat(wawel.memberships()).hasSize(3);

        AtlasPlaceView eiffel = findPlaceByName(places, "Eiffel Tower");
        assertThat(eiffel.visitStatus()).isEqualTo(VisitStatus.VISITED);
        assertThat(eiffel.visitSource()).isEqualTo(VisitSource.TIMELINE);
        assertThat(eiffel.visitCount()).isEqualTo(1);

        PlaceNoteStateView savedNote =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/note", wawel.id())
                        .body(new UpdatePlaceNoteRequest("Secret courtyard at dusk"))
                        .retrieve()
                        .body(PlaceNoteStateView.class);
        assertThat(savedNote).isNotNull();
        assertThat(savedNote.personalNote()).isEqualTo("Secret courtyard at dusk");

        LocalImportSummaryView forcedIdempotentRun =
                client.post()
                        .uri("/api/v1/imports/local?force=true")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(forcedIdempotentRun).isNotNull();
        assertThat(forcedIdempotentRun.totalTimelineMatchedVisited()).isEqualTo(5);

        AtlasPlaceView eiffelAfterIdempotentForce =
                findPlaceByName(fetchAllPlaces(client), "Eiffel Tower");
        assertThat(eiffelAfterIdempotentForce.visitCount()).isEqualTo(1);
        assertThat(findPlaceByName(fetchAllPlaces(client), "Wawel Royal Castle").personalNote())
                .isEqualTo("Secret courtyard at dusk");

        LocalImportSummaryView skippedRun =
                client.post()
                        .uri("/api/v1/imports/local")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(skippedRun).isNotNull();
        assertThat(skippedRun.accounts().getFirst().skipped()).isTrue();

        PlaceVisitStateView manualOverride =
                client.patch()
                        .uri("/api/v1/atlas/places/{id}/visit-status", eiffel.id())
                        .body(new UpdatePlaceVisitStatusRequest(VisitStatus.UNVISITED))
                        .retrieve()
                        .body(PlaceVisitStateView.class);
        assertThat(manualOverride).isNotNull();
        assertThat(manualOverride.status()).isEqualTo(VisitStatus.UNVISITED);
        assertThat(manualOverride.source()).isEqualTo(VisitSource.MANUAL_SINGLE);

        LocalImportSummaryView forcedRun =
                client.post()
                        .uri("/api/v1/imports/local?force=true")
                        .retrieve()
                        .body(LocalImportSummaryView.class);
        assertThat(forcedRun).isNotNull();
        assertThat(forcedRun.accounts().getFirst().skipped()).isFalse();
        assertThat(forcedRun.totalTimelineMatchedVisited()).isEqualTo(4);

        AtlasPlaceView eiffelAfterForce =
                fetchAllPlaces(client).stream()
                        .filter(p -> p.id().equals(eiffel.id()))
                        .findFirst()
                        .orElseThrow();
        assertThat(eiffelAfterForce.visitStatus()).isEqualTo(VisitStatus.UNVISITED);
        assertThat(eiffelAfterForce.visitSource()).isEqualTo(VisitSource.MANUAL_SINGLE);
    }

    private static void stagePersonalSyntheticTakeout() throws IOException {
        BoundaryTestData.writePolandOnly(tempRoot.resolve("boundaries"));
        Path personalDir = tempRoot.resolve("imports/personal");
        FixtureArchiveSupport.extractSyntheticTakeout(personalDir);
        Files.copy(
                FixtureArchiveSupport.syntheticTimelinePath(),
                personalDir.resolve("Timeline.json"));
    }

    private static void seedSyntheticPolandBoundary(RestClient client) {
        ResponseEntity<BoundarySeedResultView> seeded =
                client.post()
                        .uri("/api/v1/atlas/boundaries/seed")
                        .retrieve()
                        .toEntity(BoundarySeedResultView.class);
        assertThat(seeded.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
