package com.meanderatlas.atlas.domain.lists;

import com.meanderatlas.shared.UserId;

public interface ListPreferenceRepository {

    void upsert(UserId userId, ListPreference preference);

    default void ensureDefault(UserId userId, String listName) {}

    default void deleteByListName(UserId userId, String listName) {}
}
