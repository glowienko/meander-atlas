package com.meanderatlas.atlas.application;

import com.meanderatlas.atlas.ListPreferenceRequest;
import com.meanderatlas.atlas.ListPreferenceView;
import com.meanderatlas.atlas.domain.lists.ListPreference;
import com.meanderatlas.atlas.domain.lists.ListPreferenceRepository;
import com.meanderatlas.shared.CurrentUserProvider;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UpdateListPreference {

    private final ListPreferenceRepository listPreferenceRepository;
    private final CurrentUserProvider currentUserProvider;

    public UpdateListPreference(
            ListPreferenceRepository listPreferenceRepository,
            CurrentUserProvider currentUserProvider) {
        this.listPreferenceRepository = listPreferenceRepository;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public ListPreferenceView execute(ListPreferenceRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        ListPreference preference =
                new ListPreference(
                        request.accountLabel(),
                        request.listName(),
                        request.colorHex(),
                        request.hidden());
        listPreferenceRepository.upsert(currentUserProvider.currentUserId(), preference);
        return new ListPreferenceView(
                preference.accountLabel(),
                preference.listName(),
                preference.colorHex(),
                preference.hidden());
    }
}
