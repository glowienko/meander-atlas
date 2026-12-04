package com.meanderatlas.atlas;

import org.jspecify.annotations.Nullable;

public record ListPreferenceView(
        String accountLabel, String listName, @Nullable String colorHex, boolean hidden) {}
