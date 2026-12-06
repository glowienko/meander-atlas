CREATE INDEX IF NOT EXISTS idx_places_city_name_trgm ON places USING GIN (city_name gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_region_boundaries_name_trgm ON region_boundaries USING GIN (name gin_trgm_ops);
