CREATE TEMP TABLE canonical_list_name_map (
    source_name TEXT PRIMARY KEY,
    canonical_name TEXT NOT NULL
) ON COMMIT DROP;

INSERT INTO canonical_list_name_map (source_name, canonical_name)
VALUES
    ('zapisane miejsca', 'Ważne miejsca'),
    ('saved places', 'Ważne miejsca'),
    ('starred places', 'Ważne miejsca'),
    ('miejsca oznaczone gwiazdka', 'Ważne miejsca'),
    ('wazne miejsca', 'Ważne miejsca'),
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
    ('moje opinie z google maps', 'Moje opinie z Google Maps');

CREATE FUNCTION pg_temp.fold_list_name(raw TEXT) RETURNS TEXT
LANGUAGE sql IMMUTABLE STRICT AS $$
    SELECT regexp_replace(
        translate(
            lower(
                normalize(
                    btrim(regexp_replace(replace(replace(raw, chr(160), ' '), chr(8239), ' '), '\s+', ' ', 'g')),
                    NFC
                )
            ),
            'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
            'acelnoszzacelnoszz'
        ),
        '\s*\(\d+\)$',
        ''
    );
$$;

CREATE TEMP TABLE pm_ranked ON COMMIT DROP AS
SELECT
    pm.id,
    pm.place_id,
    COALESCE(m.canonical_name, pm.list_name) AS list_name,
    pm.note,
    pm.tags,
    pm.source_url,
    pm.saved_at,
    row_number() OVER (
        PARTITION BY pm.place_id, COALESCE(m.canonical_name, pm.list_name)
        ORDER BY
            CASE pm.list_kind
                WHEN 'STARRED' THEN 5
                WHEN 'FAVORITE' THEN 4
                WHEN 'WANT_TO_GO' THEN 3
                WHEN 'CUSTOM' THEN 2
                ELSE 1
            END DESC,
            (pm.note IS NOT NULL) DESC,
            pm.saved_at DESC NULLS LAST,
            pm.id
    ) AS rank
FROM place_memberships pm
LEFT JOIN canonical_list_name_map m
  ON m.source_name = pg_temp.fold_list_name(pm.list_name);

WITH donors AS (
    SELECT
        place_id,
        list_name,
        (ARRAY_AGG(note ORDER BY rank, id) FILTER (WHERE note IS NOT NULL))[1] AS note,
        (ARRAY_AGG(tags ORDER BY rank, id) FILTER (WHERE tags IS NOT NULL))[1] AS tags,
        (ARRAY_AGG(source_url ORDER BY rank, id) FILTER (WHERE source_url IS NOT NULL))[1] AS source_url,
        (ARRAY_AGG(saved_at ORDER BY rank, id) FILTER (WHERE saved_at IS NOT NULL))[1] AS saved_at
    FROM pm_ranked
    GROUP BY place_id, list_name
)
UPDATE place_memberships pm
SET note = COALESCE(pm.note, donors.note),
    tags = COALESCE(pm.tags, donors.tags),
    source_url = COALESCE(pm.source_url, donors.source_url),
    saved_at = COALESCE(pm.saved_at, donors.saved_at)
FROM donors
JOIN pm_ranked winner
  ON winner.place_id = donors.place_id
 AND winner.list_name = donors.list_name
 AND winner.rank = 1
WHERE pm.id = winner.id
  AND (
      pm.note IS NULL
      OR pm.tags IS NULL
      OR pm.source_url IS NULL
      OR pm.saved_at IS NULL
  );

DELETE FROM place_memberships pm
USING pm_ranked r
WHERE pm.id = r.id
  AND r.rank > 1;

UPDATE place_memberships pm
SET list_name = m.canonical_name
FROM canonical_list_name_map m
WHERE m.source_name = pg_temp.fold_list_name(pm.list_name)
  AND pm.list_name IS DISTINCT FROM m.canonical_name;

CREATE TEMP TABLE lp_ranked ON COMMIT DROP AS
SELECT
    lp.user_id,
    lp.list_name,
    COALESCE(m.canonical_name, lp.list_name) AS canonical_name,
    lp.hidden,
    row_number() OVER (
        PARTITION BY lp.user_id, COALESCE(m.canonical_name, lp.list_name)
        ORDER BY
            (lp.color_hex IS NOT NULL) DESC,
            lp.hidden DESC,
            lp.updated_at DESC,
            lp.list_name
    ) AS rank
FROM list_preferences lp
LEFT JOIN canonical_list_name_map m
  ON m.source_name = pg_temp.fold_list_name(lp.list_name);

UPDATE list_preferences lp
SET hidden = agg.any_hidden
FROM (
    SELECT user_id, canonical_name, bool_or(hidden) AS any_hidden
    FROM lp_ranked
    GROUP BY user_id, canonical_name
) agg
JOIN lp_ranked winner
  ON winner.user_id = agg.user_id
 AND winner.canonical_name = agg.canonical_name
 AND winner.rank = 1
WHERE lp.user_id = winner.user_id
  AND lp.list_name = winner.list_name
  AND lp.hidden IS DISTINCT FROM agg.any_hidden;

DELETE FROM list_preferences lp
USING lp_ranked r
WHERE lp.user_id = r.user_id
  AND lp.list_name = r.list_name
  AND r.rank > 1;

UPDATE list_preferences lp
SET list_name = m.canonical_name
FROM canonical_list_name_map m
WHERE m.source_name = pg_temp.fold_list_name(lp.list_name)
  AND lp.list_name IS DISTINCT FROM m.canonical_name;
