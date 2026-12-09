package com.meanderatlas.atlas.adapter.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DeleteListRequest(
        @NotBlank @Size(max = 120) String listName, @NotNull DeleteListMode mode) {}
