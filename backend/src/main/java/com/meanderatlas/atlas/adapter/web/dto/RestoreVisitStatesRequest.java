package com.meanderatlas.atlas.adapter.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record RestoreVisitStatesRequest(
        @NotEmpty @Size(max = 500) List<@NotNull @Valid VisitStateSnapshotView> snapshots) {}
