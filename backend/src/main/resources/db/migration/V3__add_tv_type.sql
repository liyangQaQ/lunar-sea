-- Add the tv (电视剧) media type to the works type check constraint.
-- Kept as a separate migration so already-applied V1/V2 checksums stay valid.

ALTER TABLE works DROP CONSTRAINT works_type_check;
ALTER TABLE works ADD CONSTRAINT works_type_check
    CHECK (type IN ('movie', 'novel', 'anime', 'manga', 'tv'));
