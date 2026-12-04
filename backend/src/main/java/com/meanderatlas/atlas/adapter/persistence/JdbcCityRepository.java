package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.cities.City;
import com.meanderatlas.atlas.domain.cities.CityRepository;
import java.sql.Statement;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCityRepository implements CityRepository {

    private static final int INSERT_BATCH_SIZE = 500;

    private static final String INSERT_SQL =
            """
            INSERT INTO cities (geoname_id, name, asciiname, country_code, admin1_code, lat, lng, population, geom)
            VALUES (:geonameId, :name, :asciiname, :countryCode, :admin1Code, :lat, :lng, :population,
                    ST_SetSRID(ST_MakePoint(:lng, :lat), 4326))
            ON CONFLICT (geoname_id) DO NOTHING
            """;

    private static final String COUNT_SQL = "SELECT COUNT(*) FROM cities";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcCityRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long count() {
        Long count = jdbcTemplate.queryForObject(COUNT_SQL, Map.of(), Long.class);
        return count == null ? 0L : count;
    }

    @Override
    public int insertAll(List<City> cities) {
        if (cities.isEmpty()) {
            return 0;
        }
        return IntStream.iterate(
                        0, start -> start < cities.size(), start -> start + INSERT_BATCH_SIZE)
                .mapToObj(start ->
                        cities.subList(start, Math.min(start + INSERT_BATCH_SIZE, cities.size())))
                .mapToInt(this::insertBatch)
                .sum();
    }

    private int insertBatch(List<City> batch) {
        SqlParameterSource[] params =
                batch.stream()
                        .map(city ->
                                new MapSqlParameterSource()
                                        .addValue("geonameId", city.geonameId())
                                        .addValue("name", city.name())
                                        .addValue("asciiname", city.asciiname())
                                        .addValue("countryCode", city.countryCode())
                                        .addValue("admin1Code", city.admin1Code(), Types.VARCHAR)
                                        .addValue("lat", city.location().latitude())
                                        .addValue("lng", city.location().longitude())
                                        .addValue("population", city.population()))
                        .toArray(SqlParameterSource[]::new);
        int[] counts = jdbcTemplate.batchUpdate(INSERT_SQL, params);
        return Arrays.stream(counts)
                .map(count -> count == Statement.SUCCESS_NO_INFO ? 1 : Math.max(0, count))
                .sum();
    }
}
