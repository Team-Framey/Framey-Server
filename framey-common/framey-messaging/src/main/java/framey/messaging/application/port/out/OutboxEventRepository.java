package framey.messaging.application.port.out;

import framey.messaging.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Outbox 이벤트의 저장, 조회 및 삭제를 위한 영속성 출력 포트
public interface OutboxEventRepository {

    // 발행할 Outbox 이벤트 저장
    OutboxEvent save(OutboxEvent event);

    // 발행 또는 재시도 시점에 도달한 이벤트 ID 목록 조회
    List<Long> findDueIds(
            Instant now,
            int limit
    );

    // 이벤트 선점을 위한 잠금 조회
    Optional<OutboxEvent> findDueByIdForUpdate(
            Long id,
            Instant now
    );

    // 선점 소유권 검증 및 발행 결과 반영을 위한 잠금 조회
    Optional<OutboxEvent> findClaimedByIdForUpdate(
            Long id,
            UUID claimToken
    );

    // 보관 기간이 지난 발행 완료 이벤트 삭제
    int deletePublishedBefore(
            Instant threshold,
            int limit
    );
}
