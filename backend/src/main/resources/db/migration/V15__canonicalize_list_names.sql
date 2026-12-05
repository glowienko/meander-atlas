WITH mapping (source_name, canonical_name) AS (
    VALUES
        ('zapisane miejsca', 'Ważne miejsca'),
        ('saved places', 'Ważne miejsca'),
        ('starred places', 'Ważne miejsca'),
        ('miejsca oznaczone gwiazdką', 'Ważne miejsca'),
        ('ważne miejsca', 'Ważne miejsca'),
        ('chcę odwiedzić', 'Chcę odwiedzić'),
        ('chce odwiedzic', 'Chcę odwiedzić'),
        ('want to go', 'Chcę odwiedzić'),
        ('ulubione miejsca', 'Ulubione miejsca'),
        ('ulubione', 'Ulubione miejsca'),
        ('favorite places', 'Ulubione miejsca'),
        ('favourite places', 'Ulubione miejsca'),
        ('favorite', 'Ulubione miejsca'),
        ('favourite', 'Ulubione miejsca'),
        ('favorites', 'Ulubione miejsca'),
        ('favourites', 'Ulubione miejsca'),
        ('google reviews', 'Moje opinie z Google Maps'),
        ('moje opinie z google maps', 'Moje opinie z Google Maps')
),
canonical AS (
    SELECT
        pm.id,
        pm.place_id,
        pm.list_kind,
        pm.note,
        pm.saved_at,
        COALESCE(m.canonical_name, pm.list_name) AS list_name
    FROM place_memberships pm
    LEFT JOIN mapping m
      ON m.source_name = regexp_replace(lower(btrim(pm.list_name)), '\s*\(\d+\)$', '')
),
ranked AS (
    SELECT
        id,
        row_number() OVER (
            PARTITION BY place_id, list_name
            ORDER BY
                CASE list_kind
                    WHEN 'STARRED' THEN 5
                    WHEN 'FAVORITE' THEN 4
                    WHEN 'WANT_TO_GO' THEN 3
                    WHEN 'CUSTOM' THEN 2
                    ELSE 1
                END DESC,
                (note IS NOT NULL) DESC,
                saved_at DESC NULLS LAST,
                id
        ) AS rank
    FROM canonical
)
DELETE FROM place_memberships pm
USING ranked r
WHERE pm.id = r.id
  AND r.rank > 1;

WITH mapping (source_name, canonical_name) AS (
    VALUES
        ('zapisane miejsca', 'Ważne miejsca'),
        ('saved places', 'Ważne miejsca'),
        ('starred places', 'Ważne miejsca'),
        ('miejsca oznaczone gwiazdką', 'Ważne miejsca'),
        ('ważne miejsca', 'Ważne miejsca'),
        ('chcę odwiedzić', 'Chcę odwiedzić'),
        ('chce odwiedzic', 'Chcę odwiedzić'),
        ('want to go', 'Chcę odwiedzić'),
        ('ulubione miejsca', 'Ulubione miejsca'),
        ('ulubione', 'Ulubione miejsca'),
        ('favorite places', 'Ulubione miejsca'),
        ('favourite places', 'Ulubione miejsca'),
        ('favorite', 'Ulubione miejsca'),
        ('favourite', 'Ulubione miejsca'),
        ('favorites', 'Ulubione miejsca'),
        ('favourites', 'Ulubione miejsca'),
        ('google reviews', 'Moje opinie z Google Maps'),
        ('moje opinie z google maps', 'Moje opinie z Google Maps')
)
UPDATE place_memberships pm
SET list_name = m.canonical_name
FROM mapping m
WHERE m.source_name = regexp_replace(lower(btrim(pm.list_name)), '\s*\(\d+\)$', '')
  AND pm.list_name IS DISTINCT FROM m.canonical_name;

WITH mapping (source_name, canonical_name) AS (
    VALUES
        ('zapisane miejsca', 'Ważne miejsca'),
        ('saved places', 'Ważne miejsca'),
        ('starred places', 'Ważne miejsca'),
        ('miejsca oznaczone gwiazdką', 'Ważne miejsca'),
        ('ważne miejsca', 'Ważne miejsca'),
        ('chcę odwiedzić', 'Chcę odwiedzić'),
        ('chce odwiedzic', 'Chcę odwiedzić'),
        ('want to go', 'Chcę odwiedzić'),
        ('ulubione miejsca', 'Ulubione miejsca'),
        ('ulubione', 'Ulubione miejsca'),
        ('favorite places', 'Ulubione miejsca'),
        ('favourite places', 'Ulubione miejsca'),
        ('favorite', 'Ulubione miejsca'),
        ('favourite', 'Ulubione miejsca'),
        ('favorites', 'Ulubione miejsca'),
        ('favourites', 'Ulubione miejsca'),
        ('google reviews', 'Moje opinie z Google Maps'),
        ('moje opinie z google maps', 'Moje opinie z Google Maps')
),
canonical AS (
    SELECT
        lp.user_id,
        lp.list_name,
        COALESCE(m.canonical_name, lp.list_name) AS canonical_name,
        lp.color_hex,
        lp.hidden,
        lp.updated_at
    FROM list_preferences lp
    LEFT JOIN mapping m
      ON m.source_name = regexp_replace(lower(btrim(lp.list_name)), '\s*\(\d+\)$', '')
),
ranked AS (
    SELECT
        user_id,
        list_name,
        row_number() OVER (
            PARTITION BY user_id, canonical_name
            ORDER BY
                (color_hex IS NOT NULL) DESC,
                hidden DESC,
                updated_at DESC,
                list_name
        ) AS rank
    FROM canonical
)
DELETE FROM list_preferences lp
USING ranked r
WHERE lp.user_id = r.user_id
  AND lp.list_name = r.list_name
  AND r.rank > 1;

WITH mapping (source_name, canonical_name) AS (
    VALUES
        ('zapisane miejsca', 'Ważne miejsca'),
        ('saved places', 'Ważne miejsca'),
        ('starred places', 'Ważne miejsca'),
        ('miejsca oznaczone gwiazdką', 'Ważne miejsca'),
        ('ważne miejsca', 'Ważne miejsca'),
        ('chcę odwiedzić', 'Chcę odwiedzić'),
        ('chce odwiedzic', 'Chcę odwiedzić'),
        ('want to go', 'Chcę odwiedzić'),
        ('ulubione miejsca', 'Ulubione miejsca'),
        ('ulubione', 'Ulubione miejsca'),
        ('favorite places', 'Ulubione miejsca'),
        ('favourite places', 'Ulubione miejsca'),
        ('favorite', 'Ulubione miejsca'),
        ('favourite', 'Ulubione miejsca'),
        ('favorites', 'Ulubione miejsca'),
        ('favourites', 'Ulubione miejsca'),
        ('google reviews', 'Moje opinie z Google Maps'),
        ('moje opinie z google maps', 'Moje opinie z Google Maps')
)
UPDATE list_preferences lp
SET list_name = m.canonical_name
FROM mapping m
WHERE m.source_name = regexp_replace(lower(btrim(lp.list_name)), '\s*\(\d+\)$', '')
  AND lp.list_name IS DISTINCT FROM m.canonical_name;
