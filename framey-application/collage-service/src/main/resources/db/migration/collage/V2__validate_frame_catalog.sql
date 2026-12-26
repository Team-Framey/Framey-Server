ALTER TABLE themes
    ADD CONSTRAINT ck_theme_content CHECK (btrim(code) <> '' AND btrim(display_name) <> '');

ALTER TABLE frame_templates
    ADD CONSTRAINT ck_frame_photo_count CHECK (photo_count BETWEEN 1 AND 6),
    ADD CONSTRAINT ck_frame_background CHECK (btrim(background_key) <> '');

ALTER TABLE frame_slots
    ADD CONSTRAINT ck_slot_number CHECK (slot_no BETWEEN 1 AND 6),
    ADD CONSTRAINT ck_slot_shape CHECK (btrim(shape_type) <> ''),
    ADD CONSTRAINT ck_slot_geometry CHECK (
        x > '-Infinity' AND x < 'Infinity'
        AND y > '-Infinity' AND y < 'Infinity'
        AND width > 0 AND width < 'Infinity'
        AND height > 0 AND height < 'Infinity'
        AND rotation_deg > '-Infinity' AND rotation_deg < 'Infinity'
    );
