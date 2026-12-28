ALTER TABLE collage_archive
    ADD CONSTRAINT ck_archive_ids CHECK (member_id > 0 AND theme_id > 0),
    ADD CONSTRAINT ck_archive_snapshot CHECK (
        btrim(theme_name) <> '' AND btrim(image_key) <> '' AND btrim(thumbnail_key) <> ''
    );
