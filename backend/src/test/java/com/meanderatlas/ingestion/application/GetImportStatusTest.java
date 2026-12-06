package com.meanderatlas.ingestion.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GetImportStatusTest {

    @Test
    void reportsActiveWhenEnabledAndEitherRunningOrAutoDrainingPendingWork() {
        assertThat(GetImportStatus.isEnrichmentActive(true, true, true, 0)).isTrue();
        assertThat(GetImportStatus.isEnrichmentActive(true, false, true, 0)).isTrue();
        assertThat(GetImportStatus.isEnrichmentActive(true, true, false, 3)).isTrue();
        assertThat(GetImportStatus.isEnrichmentActive(true, true, false, 0)).isFalse();
        assertThat(GetImportStatus.isEnrichmentActive(false, true, true, 9)).isFalse();
        assertThat(GetImportStatus.isEnrichmentActive(true, false, false, 9)).isFalse();
    }
}
