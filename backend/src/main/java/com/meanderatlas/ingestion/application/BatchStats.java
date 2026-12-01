package com.meanderatlas.ingestion.application;

record BatchStats(
        int matched,
        int upgradedCoords,
        int upgradedCategory,
        int photosAdded,
        int deferred,
        int failed,
        int skipped) {

    static final BatchStats ZERO = new BatchStats(0, 0, 0, 0, 0, 0, 0);
    static final BatchStats DEFERRED = new BatchStats(0, 0, 0, 0, 1, 0, 0);
    static final BatchStats FAILED = new BatchStats(0, 0, 0, 0, 0, 1, 0);
    static final BatchStats SKIPPED = new BatchStats(0, 0, 0, 0, 0, 0, 1);

    static BatchStats matched(
            boolean upgradedCoords, boolean upgradedCategory, boolean photoAdded) {
        return new BatchStats(
                1, upgradedCoords ? 1 : 0, upgradedCategory ? 1 : 0, photoAdded ? 1 : 0, 0, 0, 0);
    }

    BatchStats add(BatchStats other) {
        return new BatchStats(
                matched + other.matched,
                upgradedCoords + other.upgradedCoords,
                upgradedCategory + other.upgradedCategory,
                photosAdded + other.photosAdded,
                deferred + other.deferred,
                failed + other.failed,
                skipped + other.skipped);
    }
}
