package framey.archive.infrastructure.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import framey.archive.application.port.out.ProcessedEventRepository;
import framey.archive.infrastructure.persistence.query.ProcessedEventQueries;
import lombok.RequiredArgsConstructor;

/**
 * 처리 기록은 조회하지 않고 삽입만 하므로 엔티티 없이 JDBC로 쓴다. 호출한 쪽의 JPA 트랜잭션에 함께 참여한다.
 */
@Repository
@RequiredArgsConstructor
public class JdbcProcessedEventRepository implements ProcessedEventRepository {

    private final JdbcClient jdbcClient;

    @Override
    public boolean markProcessed(final UUID eventId, final String eventType, final Instant now) {
        return jdbcClient.sql(ProcessedEventQueries.INSERT_IF_ABSENT)
                .param("eventId", eventId)
                .param("eventType", eventType)
                .param("processedAt", Timestamp.from(now))
                .update() == 1;
    }
}
