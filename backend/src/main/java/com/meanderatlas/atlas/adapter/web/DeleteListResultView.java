package com.meanderatlas.atlas.adapter.web;

public record DeleteListResultView(
        String listName, DeleteListMode mode, int removedMembershipCount, int deletedPlaceCount) {}
