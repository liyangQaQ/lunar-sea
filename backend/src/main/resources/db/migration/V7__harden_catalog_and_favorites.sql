-- V7: favorites foundation, search indexes and data-integrity hardening.
-- Purely additive: existing works, genres and account rows are not modified.

-- 1. Favorites foundation ----------------------------------------------------
-- The backend API/UI for favorites will be added on top of this table.
CREATE TABLE user_favorites (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_id    BIGINT      NOT NULL REFERENCES works (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, work_id)
);

CREATE INDEX idx_user_favorites_work_id ON user_favorites (work_id);
CREATE INDEX idx_user_favorites_user_created ON user_favorites (user_id, created_at DESC);

-- 2. Keyword search indexes --------------------------------------------------
-- WorkSpecifications uses lower(title/original_title/creator) LIKE '%kw%'.
-- A GIN trigram index makes those leading-wildcard searches indexable.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX idx_works_title_trgm ON works USING gin (lower(title) gin_trgm_ops);
CREATE INDEX idx_works_original_title_trgm ON works USING gin (lower(original_title) gin_trgm_ops);
CREATE INDEX idx_works_creator_trgm ON works USING gin (lower(creator) gin_trgm_ops);

-- 3. Data-integrity checks ---------------------------------------------------
ALTER TABLE works
    ADD CONSTRAINT works_release_year_check
        CHECK (release_year IS NULL OR release_year BETWEEN 1800 AND 2200),
    ADD CONSTRAINT works_title_not_blank_check CHECK (btrim(title) <> ''),
    ADD CONSTRAINT works_summary_not_blank_check CHECK (btrim(summary) <> '');

ALTER TABLE users
    ADD CONSTRAINT users_display_name_not_blank_check CHECK (btrim(display_name) <> ''),
    ADD CONSTRAINT users_username_format_check CHECK (username ~ '^[A-Za-z0-9_]{3,24}$'),
    ADD CONSTRAINT users_avatar_color_format_check CHECK (avatar_color ~ '^#[0-9a-fA-F]{6}$'),
    ADD CONSTRAINT users_preferences_object_check CHECK (jsonb_typeof(preferences) = 'object');

-- Align the database default with the application's default preferences.
ALTER TABLE users
    ALTER COLUMN preferences SET DEFAULT
        '{"favoriteTypes": [], "weeklyDigest": true, "releaseAlerts": true, "reduceMotion": false}'::jsonb;
