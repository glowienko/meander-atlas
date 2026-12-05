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

WITH canonical AS (
    SELECT
        pm.id,
        pm.place_id,
        pm.list_kind,
        pm.note,
        pm.tags,
        pm.source_url,
        pm.saved_at,
        COALESCE(m.canonical_name, pm.list_name) AS list_name
    FROM place_memberships pm
    LEFT JOIN canonical_list_name_map m
      ON m.source_name = regexp_replace(
            translate(
                lower(
                    btrim(
                        regexp_replace(
                            replace(replace(pm.list_name, chr(160), ' '), chr(8239), ' '),
                            '\s+',
                            ' ',
                            'g'
                        )
                    )
                ),
                'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
                'acelnoszzacelnoszz'
            ),
            '\s*\(\d+\)$',
            ''
        )
),
ranked AS (
    SELECT
        id,
        place_id,
        list_name,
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
),
donors AS (
    SELECT
        ranked.place_id,
        ranked.list_name,
        (ARRAY_AGG(canonical.note ORDER BY ranked.rank, canonical.id)
            FILTER (WHERE canonical.note IS NOT NULL))[1] AS note,
        (ARRAY_AGG(canonical.tags ORDER BY ranked.rank, canonical.id)
            FILTER (WHERE canonical.tags IS NOT NULL))[1] AS tags,
        (ARRAY_AGG(canonical.source_url ORDER BY ranked.rank, canonical.id)
            FILTER (WHERE canonical.source_url IS NOT NULL))[1] AS source_url,
        (ARRAY_AGG(canonical.saved_at ORDER BY ranked.rank, canonical.id)
            FILTER (WHERE canonical.saved_at IS NOT NULL))[1] AS saved_at
    FROM canonical
    JOIN ranked ON ranked.id = canonical.id
    GROUP BY ranked.place_id, ranked.list_name
)
UPDATE place_memberships pm
SET note = COALESCE(pm.note, donors.note),
    tags = COALESCE(pm.tags, donors.tags),
    source_url = COALESCE(pm.source_url, donors.source_url),
    saved_at = COALESCE(pm.saved_at, donors.saved_at)
FROM donors
JOIN ranked winner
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

WITH canonical AS (
    SELECT
        pm.id,
        pm.place_id,
        pm.list_kind,
        pm.note,
        pm.saved_at,
        COALESCE(m.canonical_name, pm.list_name) AS list_name
    FROM place_memberships pm
    LEFT JOIN canonical_list_name_map m
      ON m.source_name = regexp_replace(
            translate(
                lower(
                    btrim(
                        regexp_replace(
                            replace(replace(pm.list_name, chr(160), ' '), chr(8239), ' '),
                            '\s+',
                            ' ',
                            'g'
                        )
                    )
                ),
                'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
                'acelnoszzacelnoszz'
            ),
            '\s*\(\d+\)$',
            ''
        )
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

UPDATE place_memberships pm
SET list_name = m.canonical_name
FROM canonical_list_name_map m
WHERE m.source_name = regexp_replace(
          translate(
              lower(
                  btrim(
                      regexp_replace(
                          replace(replace(pm.list_name, chr(160), ' '), chr(8239), ' '),
                          '\s+',
                          ' ',
                          'g'
                      )
                  )
              ),
              'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
              'acelnoszzacelnoszz'
          ),
          '\s*\(\d+\)$',
          ''
      )
  AND pm.list_name IS DISTINCT FROM m.canonical_name;

WITH canonical AS (
    SELECT
        lp.user_id,
        lp.list_name,
        COALESCE(m.canonical_name, lp.list_name) AS canonical_name,
        lp.color_hex,
        lp.hidden,
        lp.updated_at
    FROM list_preferences lp
    LEFT JOIN canonical_list_name_map m
      ON m.source_name = regexp_replace(
            translate(
                lower(
                    btrim(
                        regexp_replace(
                            replace(replace(lp.list_name, chr(160), ' '), chr(8239), ' '),
                            '\s+',
                            ' ',
                            'g'
                        )
                    )
                ),
                'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
                'acelnoszzacelnoszz'
            ),
            '\s*\(\d+\)$',
            ''
        )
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

UPDATE list_preferences lp
SET list_name = m.canonical_name
FROM canonical_list_name_map m
WHERE m.source_name = regexp_replace(
          translate(
              lower(
                  btrim(
                      regexp_replace(
                          replace(replace(lp.list_name, chr(160), ' '), chr(8239), ' '),
                          '\s+',
                          ' ',
                          'g'
                      )
                  )
              ),
              'ąćęłńóśźżĄĆĘŁŃÓŚŹŻ',
              'acelnoszzacelnoszz'
          ),
          '\s*\(\d+\)$',
          ''
      )
  AND lp.list_name IS DISTINCT FROM m.canonical_name;
