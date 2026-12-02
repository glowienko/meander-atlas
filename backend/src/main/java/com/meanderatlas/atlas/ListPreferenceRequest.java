package com.meanderatlas.atlas;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record ListPreferenceRequest(
        @NotBlank @Size(max = 120) String accountLabel,
        @NotBlank @Size(max = 160) String listName,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") @Nullable String colorHex,
        boolean hidden) {

    public ListPreferenceRequest {
        colorHex = colorHex == null || colorHex.isBlank() ? null : colorHex.trim();
    }
}
