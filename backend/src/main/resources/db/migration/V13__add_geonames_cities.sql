CREATE TABLE cities (
    geoname_id BIGINT PRIMARY KEY,
    name TEXT NOT NULL,
    asciiname TEXT NOT NULL,
    country_code TEXT NOT NULL,
    admin1_code TEXT,
    lat DOUBLE PRECISION NOT NULL,
    lng DOUBLE PRECISION NOT NULL,
    population INT NOT NULL DEFAULT 0,
    geom GEOMETRY(Point, 4326) NOT NULL
);

CREATE INDEX idx_cities_geom ON cities USING GIST (geom);
CREATE INDEX idx_cities_name_trgm ON cities USING GIN (name gin_trgm_ops);
CREATE INDEX idx_cities_asciiname_trgm ON cities USING GIN (asciiname gin_trgm_ops);
CREATE INDEX idx_cities_population ON cities (population DESC);
