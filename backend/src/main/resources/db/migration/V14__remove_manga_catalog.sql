-- Retire the manga catalog: remove its works and associations, drop orphaned
-- genre rows, and tighten the media type constraint to the remaining types.
-- Novel works remain in the catalog as hidden legacy data; reader-facing
-- stories live in the reading library and open through /books.

DELETE FROM works WHERE type = 'manga';

DELETE FROM genres g
WHERE NOT EXISTS (
    SELECT 1 FROM work_genres wg WHERE wg.genre_id = g.id
);

UPDATE users
SET preferences = jsonb_set(
        preferences,
        '{favoriteTypes}',
        COALESCE(
            (
                SELECT jsonb_agg(value)
                FROM jsonb_array_elements(preferences -> 'favoriteTypes') AS value
                WHERE value <> to_jsonb('manga'::text)
            ),
            '[]'::jsonb
        )
    )
WHERE jsonb_typeof(preferences -> 'favoriteTypes') = 'array'
  AND (preferences -> 'favoriteTypes') @> '["manga"]'::jsonb;

ALTER TABLE works DROP CONSTRAINT works_type_check;
ALTER TABLE works ADD CONSTRAINT works_type_check
    CHECK (type IN ('movie', 'novel', 'anime', 'tv'));
