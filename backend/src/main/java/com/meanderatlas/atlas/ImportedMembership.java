package com.meanderatlas.atlas;

import com.meanderatlas.shared.ListKind;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ImportedMembership(
        String listName,
        ListKind listKind,
        @Nullable String note,
        @Nullable String tags,
        @Nullable String sourceUrl,
        @Nullable Instant savedAt) {

    public ImportedMembership {
        Objects.requireNonNull(listName, "listName must not be null");
        Objects.requireNonNull(listKind, "listKind must not be null");
    }
}
