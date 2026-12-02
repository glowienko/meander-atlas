CREATE TABLE list_preferences (
    user_id UUID NOT NULL,
    account_label TEXT NOT NULL,
    list_name TEXT NOT NULL,
    color_hex TEXT,
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, account_label, list_name),
    CONSTRAINT list_preferences_color_hex_format
        CHECK (color_hex IS NULL OR color_hex ~ '^#[0-9A-Fa-f]{6}$')
);
