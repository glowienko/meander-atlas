package com.meanderatlas.atlas.adapter.web;

import com.meanderatlas.shared.ListKind;

public record MergeListResultView(
        String sourceListName,
        String targetListName,
        ListKind targetListKind,
        int movedPlaceCount,
        int removedMembershipCount) {}
