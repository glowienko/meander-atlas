package com.meanderatlas.atlas.domain.search;

public interface MatchScoring {

    boolean prefixMatch();

    double score();

    default int population() {
        return 0;
    }
}
