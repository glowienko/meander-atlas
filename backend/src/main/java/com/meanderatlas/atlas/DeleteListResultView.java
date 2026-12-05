package com.meanderatlas.atlas;

public record DeleteListResultView(
        String listName, DeleteListMode mode, int removedMembershipCount, int deletedPlaceCount) {}
