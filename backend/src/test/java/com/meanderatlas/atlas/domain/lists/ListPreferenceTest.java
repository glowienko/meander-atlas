package com.meanderatlas.atlas.domain.lists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ListPreferenceTest {

    @Test
    void normalizesListIdentityAndClearsBlankColors() {
        ListPreference preference = new ListPreference(" Ulubione ", "   ", false);

        assertThat(preference.listName()).isEqualTo("Ulubione");
        assertThat(preference.colorHex()).isNull();
        assertThat(preference.hidden()).isFalse();
    }

    @Test
    void keepsAValidHexColorAndTrimsIt() {
        ListPreference preference = new ListPreference("Ulubione", "  #1d5b4c  ", true);

        assertThat(preference.colorHex()).isEqualTo("#1d5b4c");
        assertThat(preference.hidden()).isTrue();
    }

    @Test
    void rejectsNonHexColorsAndBlankListIdentity() {
        assertThatThrownBy(() -> new ListPreference("Ulubione", "#12345", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("#RRGGBB");
        assertThatThrownBy(() -> new ListPreference("Ulubione", "teal", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ListPreference("   ", null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("listName");
    }
}
