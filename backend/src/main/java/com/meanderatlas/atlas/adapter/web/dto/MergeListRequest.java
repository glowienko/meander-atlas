package com.meanderatlas.atlas.adapter.web.dto;

import com.meanderatlas.shared.ListKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

public record MergeListRequest(
        @NotBlank @Size(max = 120) String sourceListName,
        @NotBlank @Size(max = 120) String targetListName,
        @Nullable ListKind targetListKind) {}
