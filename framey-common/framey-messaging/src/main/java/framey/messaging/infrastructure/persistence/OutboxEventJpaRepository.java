package framey.messaging.infrastructure.persistence;

import framey.messaging.domain.model.OutboxEvent;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static framey.messaging.infrastructure.persistence.query.OutboxEventQueries.DELETE_PUBLISHED_BEFORE;
import static framey.messaging.infrastructure.persistence.query.OutboxEventQueries.FIND_CLAIMED_BY_ID_FOR_UPDATE;
import static framey.messaging.infrastructure.persistence.query.OutboxEventQueries.FIND_DUE_BY_ID_FOR_UPDATE;
import static framey.messaging.infrastructure.persistence.query.OutboxEventQueries.FIND_DUE_IDS;

// Outbox 이벤트의 JPA 기반 영속성 처리
public interface OutboxEventJpaRepository
        extends JpaRepository<OutboxEvent, Long> {

    // 발행 또는 재시도 시점에 도달한 이벤트 ID 목록 조회
    @Query(FIND_DUE_IDS)
    List<Long> findDueIds(
            @Param("now") Instant now,
            Limit limit
    );

    // 행 잠금을 획득하여 발행 가능한 이벤트 조회
    @Query(value = FIND_DUE_BY_ID_FOR_UPDATE, nativeQuery = true)
    Optional<OutboxEvent> findDueByIdForUpdate(
            @Param("id") Long id,
            @Param("now") Instant now
    );

    // 선점 토큰이 일치하는 이벤트를 잠금 상태로 조회
    @Query(value = FIND_CLAIMED_BY_ID_FOR_UPDATE, nativeQuery = true)
    Optional<OutboxEvent> findClaimedByIdForUpdate(
            @Param("id") Long id,
            @Param("claimToken") UUID claimToken
    );

    // 고유 이벤트 ID를 기준으로 이벤트 조회
    Optional<OutboxEvent> findByEventId(UUID eventId);

    // 보관 기간이 지난 발행 완료 이벤트를 배치 단위로 삭제
    @Modifying
    @Query(value = DELETE_PUBLISHED_BEFORE, nativeQuery = true)
    int deletePublishedBefore(
            @Param("threshold") Instant threshold,
            @Param("limit") int limit
    );
}
