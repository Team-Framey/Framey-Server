CREATE TABLE outbox_event (
    id             BIGSERIAL     PRIMARY KEY,
    event_id       UUID          NOT NULL,
    routing_key    VARCHAR(200)  NOT NULL,
    payload        TEXT          NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    retry_count    INTEGER       NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    published_at   TIMESTAMPTZ,
    next_retry_at  TIMESTAMPTZ   NOT NULL,
    claim_token    UUID,
    created_at     TIMESTAMPTZ   NOT NULL,
    updated_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT uk_outbox_event_event_id UNIQUE (event_id)
);

-- Relay: 재시도 시각이 된 PENDING 이벤트 조회
CREATE INDEX idx_outbox_event_status_next_retry ON outbox_event (status, next_retry_at, id);

-- Cleaner: 보관 기간이 지난 PUBLISHED 이벤트 삭제
CREATE INDEX idx_outbox_event_status_published_at ON outbox_event (status, published_at);
