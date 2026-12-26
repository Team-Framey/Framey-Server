CREATE TABLE used_refresh_tokens (
    session_id         UUID        NOT NULL REFERENCES member_sessions(session_id) ON DELETE CASCADE,
    token_hash         BYTEA       NOT NULL,
    request_id         UUID        NOT NULL,
    used_at            TIMESTAMPTZ NOT NULL,
    successor_hash     BYTEA       NOT NULL,
    encrypted_response TEXT,
    retry_until        TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (session_id, token_hash),
    CHECK (retry_until > used_at)
);

CREATE INDEX idx_used_refresh_tokens_retry_until ON used_refresh_tokens (retry_until)
    WHERE encrypted_response IS NOT NULL;
