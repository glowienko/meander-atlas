package com.meanderatlas.ingestion.domain.takeout;

import static org.assertj.core.api.Assertions.assertThat;

import com.meanderatlas.shared.ListKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CanonicalListNameTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Zapisane miejsca",
                "zapisane miejsca",
                "Saved places",
                "saved places",
                "Starred places",
                "Miejsca oznaczone gwiazdką",
                "Ważne miejsca"
            })
    void mapsEveryStarredSourceNameToImportantPlaces(String sourceName) {
        assertThat(CanonicalListName.canonicalize(sourceName))
                .isEqualTo(CanonicalListName.IMPORTANT_PLACES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Chcę odwiedzić", "chcę odwiedzić", "Want to go", "want to go"})
    void mapsEveryWantToGoSourceNameToThePolishCanonical(String sourceName) {
        assertThat(CanonicalListName.canonicalize(sourceName))
                .isEqualTo(CanonicalListName.WANT_TO_GO);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Ulubione miejsca",
                "ulubione miejsca",
                "Ulubione",
                "Favorite places",
                "Favorite",
                "Favourite places",
                "Favourites"
            })
    void mapsEveryFavoriteSourceNameToFavorites(String sourceName) {
        assertThat(CanonicalListName.canonicalize(sourceName))
                .isEqualTo(CanonicalListName.FAVORITES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Google Reviews", "google reviews", "Moje opinie z Google Maps"})
    void mapsEveryReviewSourceNameToReviews(String sourceName) {
        assertThat(CanonicalListName.canonicalize(sourceName)).isEqualTo(CanonicalListName.REVIEWS);
    }

    @ParameterizedTest
    @CsvSource({
        "Saved places(1), Ważne miejsca",
        "Saved places (2), Ważne miejsca",
        "Want to go(3), Chcę odwiedzić",
        "Ulubione miejsca(10), Ulubione miejsca"
    })
    void ignoresTakeoutDuplicateSuffixes(String sourceName, String expected) {
        assertThat(CanonicalListName.canonicalize(sourceName)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Ważne miejsca",
                "Chcę odwiedzić",
                "Ulubione miejsca",
                "Moje opinie z Google Maps"
            })
    void canonicalNamesAreIdempotent(String canonicalName) {
        assertThat(CanonicalListName.canonicalize(canonicalName)).isEqualTo(canonicalName);
    }

    @Test
    void keepsCustomListNamesIncludingDuplicateSuffix() {
        assertThat(CanonicalListName.canonicalize("Kraków Food")).isEqualTo("Kraków Food");
        assertThat(CanonicalListName.canonicalize("  Kraków   Food (1) "))
                .isEqualTo("Kraków Food (1)");
    }

    @Test
    void fallsBackToImportantPlacesForBlankNames() {
        assertThat(CanonicalListName.canonicalize("   "))
                .isEqualTo(CanonicalListName.IMPORTANT_PLACES);
    }

    @Test
    void derivesSavedListKindsFromCanonicalNames() {
        assertThat(CanonicalListName.kindOf(CanonicalListName.IMPORTANT_PLACES))
                .contains(ListKind.STARRED);
        assertThat(CanonicalListName.kindOf(CanonicalListName.WANT_TO_GO))
                .contains(ListKind.WANT_TO_GO);
        assertThat(CanonicalListName.kindOf(CanonicalListName.FAVORITES))
                .contains(ListKind.FAVORITE);
    }

    @Test
    void leavesReviewAndCustomNamesWithoutASavedListKind() {
        assertThat(CanonicalListName.kindOf(CanonicalListName.REVIEWS)).isEmpty();
        assertThat(CanonicalListName.kindOf("Kraków Food")).isEmpty();
    }
}
