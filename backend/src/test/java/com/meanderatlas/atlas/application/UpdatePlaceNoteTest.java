package com.meanderatlas.atlas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meanderatlas.atlas.PlaceNoteStateView;
import com.meanderatlas.atlas.UpdatePlaceNoteRequest;
import com.meanderatlas.shared.CategorySource;
import com.meanderatlas.shared.CoordSource;
import com.meanderatlas.shared.DerivedRole;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.PlaceCategory;
import com.meanderatlas.shared.PlaceId;
import com.meanderatlas.shared.UserId;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UpdatePlaceNoteTest {

    private static final UserId USER_ID =
            new UserId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    @Test
    void trimsAndPersistsPersonalNoteAndClearsBlankValues() {
        FakeAtlasPlaceRepository repo = new FakeAtlasPlaceRepository();
        PlaceId placeId =
                repo.insertImportedPlace(
                        USER_ID,
                        "Wawel Royal Castle",
                        new GeoPoint(50.054, 19.935),
                        CoordSource.TAKEOUT,
                        null,
                        null,
                        PlaceCategory.LANDMARK,
                        "castle",
                        CategorySource.HEURISTIC,
                        DerivedRole.MUST_SEE,
                        "PL",
                        "Krakow");
        UpdatePlaceNote useCase = new UpdatePlaceNote(repo, () -> USER_ID);

        PlaceNoteStateView updated =
                useCase.execute(
                        placeId.value(),
                        new UpdatePlaceNoteRequest("  Return for the courtyard at dusk.  "));

        assertThat(updated.placeId()).isEqualTo(placeId.value());
        assertThat(updated.personalNote()).isEqualTo("Return for the courtyard at dusk.");
        assertThat(repo.place(placeId).personalNote).isEqualTo("Return for the courtyard at dusk.");

        PlaceNoteStateView cleared =
                useCase.execute(placeId.value(), new UpdatePlaceNoteRequest("   "));
        assertThat(cleared.personalNote()).isNull();
        assertThat(repo.place(placeId).personalNote).isNull();

        String paddedMaximum = " " + "x".repeat(2000) + " ";
        PlaceNoteStateView maximum =
                useCase.execute(placeId.value(), new UpdatePlaceNoteRequest(paddedMaximum));
        assertThat(maximum.personalNote()).hasSize(2000);
        assertThat(repo.place(placeId).personalNote).hasSize(2000);
    }

    @Test
    void rejectsNotesAboveLimitAndUnknownPlaces() {
        FakeAtlasPlaceRepository repo = new FakeAtlasPlaceRepository();
        PlaceId placeId =
                repo.insertImportedPlace(
                        USER_ID,
                        "Gobekli Tepe",
                        new GeoPoint(37.223, 38.922),
                        CoordSource.TAKEOUT,
                        null,
                        null,
                        PlaceCategory.LANDMARK,
                        "archaeological_site",
                        CategorySource.HEURISTIC,
                        DerivedRole.MUST_SEE,
                        "TR",
                        null);
        UpdatePlaceNote useCase = new UpdatePlaceNote(repo, () -> USER_ID);

        String tooLong = "x".repeat(UpdatePlaceNoteRequest.MAX_PERSONAL_NOTE_LENGTH + 1);
        assertThatThrownBy(
                        () -> useCase.execute(placeId.value(), new UpdatePlaceNoteRequest(tooLong)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2000");

        assertThatThrownBy(() ->
                        useCase.execute(UUID.randomUUID(), new UpdatePlaceNoteRequest("Nowhere")))
                .isInstanceOf(NoSuchElementException.class);
    }
}
