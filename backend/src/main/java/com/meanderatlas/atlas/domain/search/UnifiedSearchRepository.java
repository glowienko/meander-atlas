package com.meanderatlas.atlas.domain.search;

import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.shared.UserId;
import java.util.List;

public interface UnifiedSearchRepository {

    default void prepareSearch() {}

    List<PlaceMatch> searchPlaces(UserId userId, String query, int maxResults);

    List<CityMatch> searchCities(String query, int maxResults);

    List<RegionMatch> searchRegions(RegionLevel level, String query, int maxResults);
}
