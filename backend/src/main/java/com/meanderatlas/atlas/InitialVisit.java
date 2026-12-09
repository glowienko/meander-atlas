package com.meanderatlas.atlas;

import com.meanderatlas.shared.VisitSource;
import com.meanderatlas.shared.VisitStatus;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record InitialVisit(VisitStatus status, VisitSource source, @Nullable Instant observedAt) {

    public InitialVisit {
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(source, "source must not be null");
    }

    public static @Nullable InitialVisit ofNullable(
            @Nullable VisitStatus status,
            @Nullable VisitSource source,
            @Nullable Instant observedAt) {
        if (status == null || source == null) {
            return null;
        }
        return new InitialVisit(status, source, observedAt);
    }
}
