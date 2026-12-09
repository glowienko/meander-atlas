package com.meanderatlas.atlas.adapter.web.dto;

import com.meanderatlas.shared.VisitStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePlaceVisitStatusRequest(@NotNull VisitStatus status) {}
