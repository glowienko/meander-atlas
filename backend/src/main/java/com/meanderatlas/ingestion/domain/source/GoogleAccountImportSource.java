package com.meanderatlas.ingestion.domain.source;

import java.util.List;

public record GoogleAccountImportSource(
        String googleAccount, String contentSha256, List<DiscoveredImportFile> files) {}
