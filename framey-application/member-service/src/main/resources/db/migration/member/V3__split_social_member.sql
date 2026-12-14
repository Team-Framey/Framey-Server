CREATE TABLE social_members (
    social_member_id BIGSERIAL     PRIMARY KEY,
    member_id        BIGINT        NOT NULL,
    provider         VARCHAR(20)   NOT NULL,
    provider_id      VARCHAR(255)  NOT NULL,
    name             VARCHAR(255),
    email            VARCHAR(255),
    created_at       TIMESTAMPTZ   NOT NULL,
    CONSTRAINT fk_social_member_member FOREIGN KEY (member_id) REFERENCES members (member_id),
    CONSTRAINT uk_social_member_provider UNIQUE (provider, provider_id),
    CONSTRAINT uk_social_member_member UNIQUE (member_id),
    CONSTRAINT uk_social_member_email UNIQUE (email)
);

INSERT INTO social_members (member_id, provider, provider_id, name, email, created_at)
SELECT member_id, provider, provider_id, NULLIF(BTRIM(name), ''), LOWER(NULLIF(BTRIM(email), '')), created_at
FROM members;

-- 탈퇴 상태는 withdrawn_at
UPDATE members SET withdrawn_at = COALESCE(withdrawn_at, updated_at) WHERE deleted;

UPDATE members SET nickname = 'member_' || member_id WHERE nickname IS NULL OR BTRIM(nickname) = '';

ALTER TABLE members DROP CONSTRAINT uk_member_email;
ALTER TABLE members DROP CONSTRAINT uk_member_provider;
ALTER TABLE members DROP COLUMN provider;
ALTER TABLE members DROP COLUMN provider_id;
ALTER TABLE members DROP COLUMN name;
ALTER TABLE members DROP COLUMN email;
ALTER TABLE members DROP COLUMN deleted;
ALTER TABLE members ALTER COLUMN nickname SET NOT NULL;
ALTER TABLE members ALTER COLUMN profile_image_url TYPE TEXT;
ALTER TABLE members ADD CONSTRAINT uk_member_nickname UNIQUE (nickname);
