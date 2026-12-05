package com.meanderatlas.atlas.domain.cities;

import java.util.List;

public interface CityRepository {

    long count();

    int insertAll(List<City> cities);
}
