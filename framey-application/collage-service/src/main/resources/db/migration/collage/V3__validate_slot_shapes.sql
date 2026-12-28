UPDATE frame_slots SET shape_type = 'RECTANGLE' WHERE shape_type = 'RECT';
UPDATE frame_slots SET shape_type = 'ELLIPSE' WHERE shape_type = 'CIRCLE' AND width = height;
UPDATE frame_slots SET mask_key = NULL WHERE mask_key !~ '[^[:space:]]';

ALTER TABLE frame_slots
    DROP CONSTRAINT ck_slot_shape,
    ADD CONSTRAINT ck_slot_shape_mask CHECK (
        (shape_type IN ('RECTANGLE', 'ELLIPSE') AND mask_key IS NULL)
        OR (shape_type = 'MASK' AND mask_key IS NOT NULL AND mask_key ~ '[^[:space:]]')
    );
