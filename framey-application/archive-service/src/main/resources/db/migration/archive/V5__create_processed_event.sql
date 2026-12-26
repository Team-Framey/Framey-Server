-- 여러 서비스가 같은 스키마를 쓰므로 서비스 접두어를 붙인다
CREATE TABLE archive_processed_event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(100) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);
