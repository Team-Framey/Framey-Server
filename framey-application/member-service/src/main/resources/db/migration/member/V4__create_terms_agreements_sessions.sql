CREATE TABLE terms_versions (
    terms_version_id BIGSERIAL PRIMARY KEY,
    terms_code       VARCHAR(40)  NOT NULL,
    version          VARCHAR(40)  NOT NULL,
    title            VARCHAR(150) NOT NULL,
    action_type      VARCHAR(20)  NOT NULL,
    is_required      BOOLEAN      NOT NULL,
    content_ref      TEXT         NOT NULL,
    effective_at     TIMESTAMPTZ  NOT NULL,
    ends_at          TIMESTAMPTZ,
    display_order    INTEGER      NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_terms_version_code_version UNIQUE (terms_code, version),
    CONSTRAINT ck_terms_version_period CHECK (ends_at IS NULL OR ends_at > effective_at),
    CONSTRAINT ck_terms_version_action CHECK (action_type IN ('AGREE', 'CONFIRM'))
);

CREATE TABLE member_agreements (
    agreement_id     BIGSERIAL PRIMARY KEY,
    member_id        BIGINT       NOT NULL,
    terms_version_id BIGINT       NOT NULL,
    response         VARCHAR(20)  NOT NULL,
    recorded_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_member_agreement_member FOREIGN KEY (member_id) REFERENCES members (member_id),
    CONSTRAINT fk_member_agreement_terms FOREIGN KEY (terms_version_id) REFERENCES terms_versions (terms_version_id),
    CONSTRAINT ck_member_agreement_response CHECK (response IN ('AGREED', 'CONFIRMED', 'REJECTED', 'WITHDRAWN'))
);

CREATE INDEX idx_member_agreement_history ON member_agreements (member_id, terms_version_id, recorded_at DESC, agreement_id DESC);
CREATE INDEX idx_member_agreement_terms ON member_agreements (terms_version_id);

CREATE TABLE member_sessions (
    session_id         UUID PRIMARY KEY,
    member_id          BIGINT      NOT NULL,
    refresh_token_hash BYTEA       NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    last_used_at       TIMESTAMPTZ NOT NULL,
    expires_at         TIMESTAMPTZ NOT NULL,
    revoked_at         TIMESTAMPTZ,
    revoke_reason      VARCHAR(30),
    CONSTRAINT uk_member_session_token_hash UNIQUE (refresh_token_hash),
    CONSTRAINT fk_member_session_member FOREIGN KEY (member_id) REFERENCES members (member_id),
    CONSTRAINT ck_member_session_expiry CHECK (expires_at > last_used_at),
    CONSTRAINT ck_member_session_revoked CHECK (revoked_at IS NOT NULL OR revoke_reason IS NULL)
);

CREATE INDEX idx_member_session_member ON member_sessions (member_id);
CREATE INDEX idx_member_session_expires ON member_sessions (expires_at) WHERE revoked_at IS NULL;
