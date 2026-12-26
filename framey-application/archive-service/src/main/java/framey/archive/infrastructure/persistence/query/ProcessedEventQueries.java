package framey.archive.infrastructure.persistence.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ProcessedEventQueries {

    public static final String INSERT_IF_ABSENT = """
            INSERT INTO archive_processed_event (event_id, event_type, processed_at)
            VALUES (:eventId, :eventType, :processedAt)
            ON CONFLICT (event_id) DO NOTHING
            """;
}
