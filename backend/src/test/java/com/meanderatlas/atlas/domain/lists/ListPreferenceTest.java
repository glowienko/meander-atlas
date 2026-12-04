package com.meanderatlas.atlas.domain.lists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ListPreferenceTest {

    @Test
    void normalizesListIdentityAndClearsBlankColors() {
        ListPreference preference = new ListPreference(" personal ", " Ulubione ", "   ", false);

        assertThat(preference.accountLabel()).isEqualTo("personal");
        assertThat(preference.listName()).isEqualTo("Ulubione");
        assertThat(preference.colorHex()).isNull();
        assertThat(preference.hidden()).isFalse();
    }

    @Test
    void keepsAValidHexColorAndTrimsIt() {
        ListPreference preference = new ListPreference("personal", "Ulubione", "  #1d5b4c  ", true);

        assertThat(preference.colorHex()).isEqualTo("#1d5b4c");
        assertThat(preference.hidden()).isTrue();
    }

    @Test
    void rejectsNonHexColorsAndBlankListIdentity() {
        assertThatThrownBy(() -> new ListPreference("personal", "Ulubione", "#12345", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("#RRGGBB");
        assertThatThrownBy(() -> new ListPreference("personal", "Ulubione", "teal", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ListPreference("personal", "   ", null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("listName");
        assertThatThrownBy(() -> new ListPreference("  ", "Ulubione", null, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("accountLabel");
    }
}
