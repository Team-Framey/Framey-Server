ALTER TABLE collage_archive
    ADD COLUMN slot_no INTEGER,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

WITH numbered AS (
    SELECT archive_id, row_number() OVER (PARTITION BY member_id ORDER BY archive_id) AS slot_no
    FROM collage_archive
)
UPDATE collage_archive AS archive
SET slot_no = numbered.slot_no
FROM numbered
WHERE archive.archive_id = numbered.archive_id;

ALTER TABLE collage_archive
    ALTER COLUMN slot_no SET NOT NULL,
    ADD CONSTRAINT ck_archive_slot CHECK (slot_no BETWEEN 1 AND 100),
    ADD CONSTRAINT uk_archive_member_slot UNIQUE (member_id, slot_no);

CREATE INDEX idx_archive_member_cursor ON collage_archive (member_id, saved_at DESC, archive_id DESC);
DROP INDEX idx_archived_collage_member_saved;
