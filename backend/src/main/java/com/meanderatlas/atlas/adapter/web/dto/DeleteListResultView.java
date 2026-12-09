package com.meanderatlas.atlas.adapter.web.dto;

public record DeleteListResultView(
        String listName, DeleteListMode mode, int removedMembershipCount, int deletedPlaceCount) {}
