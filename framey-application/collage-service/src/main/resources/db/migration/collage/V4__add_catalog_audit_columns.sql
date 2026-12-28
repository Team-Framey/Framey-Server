ALTER TABLE themes
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD COLUMN deleted_at TIMESTAMPTZ;
UPDATE themes SET updated_at = created_at;
ALTER TABLE themes ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE frame_templates
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD COLUMN deleted_at TIMESTAMPTZ;
UPDATE frame_templates SET updated_at = created_at;
ALTER TABLE frame_templates ALTER COLUMN updated_at SET NOT NULL;
