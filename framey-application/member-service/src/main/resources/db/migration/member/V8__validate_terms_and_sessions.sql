ALTER TABLE terms_versions
    ADD CONSTRAINT ck_terms_content CHECK (
        btrim(terms_code) <> '' AND btrim(version) <> '' AND btrim(title) <> '' AND btrim(content_ref) <> ''
    );

ALTER TABLE member_sessions
    ADD CONSTRAINT ck_session_token_hash CHECK (octet_length(refresh_token_hash) > 0),
    ADD CONSTRAINT ck_session_revocation_reason CHECK (revoked_at IS NULL OR revoke_reason IS NOT NULL);
