CREATE TABLE members (
    member_id            BIGSERIAL     PRIMARY KEY,
    provider             VARCHAR(20)   NOT NULL,
    provider_id          VARCHAR(255)  NOT NULL,
    name                 VARCHAR(100)  NOT NULL,
    nickname             VARCHAR(255),
    profile_image_url    VARCHAR(255),
    email                VARCHAR(255),
    onboarding_completed BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted              BOOLEAN       NOT NULL DEFAULT FALSE,
    last_login_at        TIMESTAMPTZ,
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    withdrawn_at         TIMESTAMPTZ,
    CONSTRAINT uk_member_email UNIQUE (email),
    CONSTRAINT uk_member_provider UNIQUE (provider, provider_id)
);
