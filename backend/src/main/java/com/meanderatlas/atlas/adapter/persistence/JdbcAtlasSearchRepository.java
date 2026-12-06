package com.meanderatlas.atlas.adapter.persistence;

import com.meanderatlas.atlas.domain.RegionLevel;
import com.meanderatlas.atlas.domain.places.BoundingBox;
import com.meanderatlas.atlas.domain.search.CityMatch;
import com.meanderatlas.atlas.domain.search.PlaceMatch;
import com.meanderatlas.atlas.domain.search.RegionMatch;
import com.meanderatlas.atlas.domain.search.UnifiedSearchRepository;
import com.meanderatlas.shared.GeoPoint;
import com.meanderatlas.shared.UserId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true, propagation = Propagation.MANDATORY)
class JdbcAtlasSearchRepository implements UnifiedSearchRepository {

    private static final String WORD_SIMILARITY_THRESHOLD = "0.4";

    private static final String SET_WORD_SIMILARITY_SQL =
            "SELECT set_config('pg_trgm.word_similarity_threshold', :threshold, true)";

    private static final String PLACE_SEARCH_SQL =
            """
            SELECT
                p.id,
                p.canonical_name AS label,
                p.city_name AS sublabel,
                ST_Y(p.geom) AS lat,
                ST_X(p.geom) AS lng,
                p.canonical_name ILIKE :prefixPattern ESCAPE '\\' AS prefix_match,
                GREATEST(
                    word_similarity(:q, p.canonical_name),
                    COALESCE(word_similarity(:q, p.city_name), 0.0)) AS score
            FROM places p
            WHERE p.user_id = :userId
              AND p.geom IS NOT NULL
              AND (
                  p.canonical_name ILIKE :containsPattern ESCAPE '\\'
                  OR p.city_name ILIKE :containsPattern ESCAPE '\\'
                  OR :q <% p.canonical_name
                  OR :q <% p.city_name
              )
            ORDER BY prefix_match DESC, score DESC, p.canonical_name ASC
            LIMIT :maxResults
            """;

    private static final String CITY_SEARCH_SQL =
            """
            SELECT
                c.geoname_id,
                c.name,
                c.country_code,
                ST_Y(c.geom) AS lat,
                ST_X(c.geom) AS lng,
                c.population,
                (c.name ILIKE :prefixPattern ESCAPE '\\' OR c.asciiname ILIKE :prefixPattern ESCAPE '\\') AS prefix_match,
                GREATEST(word_similarity(:q, c.name), word_similarity(:q, c.asciiname)) AS score
            FROM cities c
            WHERE c.name ILIKE :containsPattern ESCAPE '\\'
               OR c.asciiname ILIKE :containsPattern ESCAPE '\\'
               OR :q <% c.name
               OR :q <% c.asciiname
            ORDER BY
                prefix_match DESC,
                (c.name ILIKE :containsPattern ESCAPE '\\' OR c.asciiname ILIKE :containsPattern ESCAPE '\\') DESC,
                c.population DESC,
                score DESC,
                c.name ASC
            LIMIT :maxResults
            """;

    private static final String ADMIN1_SUBLABEL =
            """
            COALESCE(
                (SELECT country.name
                 FROM region_boundaries country
                 WHERE country.region_level = 'COUNTRY'
                   AND country.country_code = rb.country_code
                 ORDER BY country.name
                 LIMIT 1),
                rb.country_code)
            """;

    private static final String COUNTRY_SUBLABEL = "rb.country_code";

    private final NamedParameterJdbcTemplate jdbcTemplate;

    JdbcAtlasSearchRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void prepareSearch() {
        jdbcTemplate.queryForObject(
                SET_WORD_SIMILARITY_SQL,
                new MapSqlParameterSource("threshold", WORD_SIMILARITY_THRESHOLD),
                String.class);
    }

    @Override
    public List<PlaceMatch> searchPlaces(UserId userId, String query, int maxResults) {
        MapSqlParameterSource params = commonParams(query, maxResults);
        params.addValue("userId", userId.value());
        return jdbcTemplate.query(PLACE_SEARCH_SQL, params, placeMapper());
    }

    @Override
    public List<CityMatch> searchCities(String query, int maxResults) {
        return jdbcTemplate.query(CITY_SEARCH_SQL, commonParams(query, maxResults), cityMapper());
    }

    @Override
    public List<RegionMatch> searchRegions(RegionLevel level, String query, int maxResults) {
        String sublabel = level == RegionLevel.ADMIN1 ? ADMIN1_SUBLABEL : COUNTRY_SUBLABEL;
        String sql =
                """
                SELECT
                    rb.code,
                    rb.name,
                    %s AS sublabel,
                    ST_Y(ST_Centroid(rb.simplified_geom)) AS lat,
                    ST_X(ST_Centroid(rb.simplified_geom)) AS lng,
                    COALESCE(rb.focus_min_lng, ST_XMin(rb.simplified_geom)) AS min_lng,
                    COALESCE(rb.focus_min_lat, ST_YMin(rb.simplified_geom)) AS min_lat,
                    COALESCE(rb.focus_max_lng, ST_XMax(rb.simplified_geom)) AS max_lng,
                    COALESCE(rb.focus_max_lat, ST_YMax(rb.simplified_geom)) AS max_lat,
                    rb.name ILIKE :prefixPattern ESCAPE '\\' AS prefix_match,
                    word_similarity(:q, rb.name) AS score
                FROM region_boundaries rb
                WHERE rb.region_level = :regionLevel
                  AND (
                      rb.name ILIKE :containsPattern ESCAPE '\\'
                      OR :q <%% rb.name
                  )
                ORDER BY prefix_match DESC, score DESC, rb.name ASC
                LIMIT :maxResults
                """
                        .formatted(sublabel);
        MapSqlParameterSource params = commonParams(query, maxResults);
        params.addValue("regionLevel", level.name());
        return jdbcTemplate.query(sql, params, regionMapper());
    }

    private static MapSqlParameterSource commonParams(String query, int maxResults) {
        return new MapSqlParameterSource()
                .addValue("q", query)
                .addValue("prefixPattern", likePrefixPattern(query))
                .addValue("containsPattern", likeSubstringPattern(query))
                .addValue("maxResults", maxResults);
    }

    private static String likeSubstringPattern(String raw) {
        return "%" + escapeLikeWildcards(raw) + "%";
    }

    private static String likePrefixPattern(String raw) {
        return escapeLikeWildcards(raw) + "%";
    }

    private static String escapeLikeWildcards(String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static RowMapper<PlaceMatch> placeMapper() {
        return (rs, rowNum) ->
                new PlaceMatch(
                        JdbcRowReaders.requiredUuid(rs, "id"),
                        JdbcRowReaders.requiredString(rs, "label"),
                        rs.getString("sublabel"),
                        locationOf(rs),
                        rs.getBoolean("prefix_match"),
                        rs.getDouble("score"));
    }

    private static RowMapper<CityMatch> cityMapper() {
        return (rs, rowNum) ->
                new CityMatch(
                        rs.getLong("geoname_id"),
                        JdbcRowReaders.requiredString(rs, "name"),
                        JdbcRowReaders.requiredString(rs, "country_code"),
                        locationOf(rs),
                        rs.getInt("population"),
                        rs.getBoolean("prefix_match"),
                        rs.getDouble("score"));
    }

    private static RowMapper<RegionMatch> regionMapper() {
        return (rs, rowNum) ->
                new RegionMatch(
                        JdbcRowReaders.requiredString(rs, "code"),
                        JdbcRowReaders.requiredString(rs, "name"),
                        JdbcRowReaders.requiredString(rs, "sublabel"),
                        locationOf(rs),
                        new BoundingBox(
                                rs.getDouble("min_lng"),
                                rs.getDouble("min_lat"),
                                rs.getDouble("max_lng"),
                                rs.getDouble("max_lat")),
                        rs.getBoolean("prefix_match"),
                        rs.getDouble("score"));
    }

    private static GeoPoint locationOf(ResultSet rs) throws SQLException {
        return new GeoPoint(rs.getDouble("lat"), rs.getDouble("lng"));
    }
}
