WITH ranked AS (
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
                saved_at DESC NULLS LAST,
                id
        ) AS rank
    FROM place_memberships
)
DELETE FROM place_memberships pm
USING ranked r
WHERE pm.id = r.id
  AND r.rank > 1;

ALTER TABLE place_memberships DROP COLUMN account_label;
ALTER TABLE place_memberships
    ADD CONSTRAINT place_memberships_place_id_list_name_key UNIQUE (place_id, list_name);
CREATE INDEX idx_place_memberships_user_list ON place_memberships (user_id, list_name);

DELETE FROM list_preferences older
USING list_preferences newer
WHERE older.user_id = newer.user_id
  AND older.list_name = newer.list_name
  AND (older.updated_at, older.account_label) < (newer.updated_at, newer.account_label);

ALTER TABLE list_preferences DROP COLUMN account_label;
ALTER TABLE list_preferences ADD PRIMARY KEY (user_id, list_name);

ALTER TABLE import_batches RENAME COLUMN account_label TO google_account;
ALTER TABLE import_records RENAME COLUMN account_label TO google_account;
ALTER TABLE import_batches
    RENAME CONSTRAINT import_batches_user_id_account_label_content_sha256_key
    TO import_batches_user_id_google_account_content_sha256_key;
