package com.meanderatlas.atlas.domain.lists;

import com.meanderatlas.atlas.domain.RegionCodeNormalizer;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public record ListPreference(
        String accountLabel, String listName, @Nullable String colorHex, boolean hidden) {

    private static final Pattern COLOR_HEX_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    public ListPreference {
        accountLabel = requireText(accountLabel, "accountLabel");
        listName = requireText(listName, "listName");
        colorHex = RegionCodeNormalizer.trimToNull(colorHex);
        if (colorHex != null && !COLOR_HEX_PATTERN.matcher(colorHex).matches()) {
            throw new IllegalArgumentException("colorHex must match #RRGGBB");
        }
    }

    private static String requireText(String value, String field) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return trimmed;
    }
}
