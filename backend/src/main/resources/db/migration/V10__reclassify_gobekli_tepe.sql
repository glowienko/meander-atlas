UPDATE places
SET category = 'LANDMARK',
    subcategory = 'archaeological_site',
    category_source = 'OPEN_CATALOG',
    updated_at = now()
WHERE osm_id = 'way/124331302'
  AND category = 'NATURE_PARK'
  AND subcategory = 'nature_reserve';
