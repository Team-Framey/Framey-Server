package framey.messaging.application.service;

import framey.messaging.application.port.out.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

@Slf4j
@RequiredArgsConstructor
public class OutboxCleaner {

    private final OutboxEventRepository repository;
    private final TransactionOperations transaction;

    public int cleanUp(
            final Duration retention,
            final int batchSize,
            final int maxBatches
    ) {
        final Instant threshold = Instant.now().minus(retention);

        int total = 0;

        for (int batch = 0; batch < maxBatches; batch++) {
            final int count = Objects.requireNonNull(
                    transaction.execute(
                            status -> repository.deletePublishedBefore(
                                    threshold,
                                    batchSize
                            )
                    ),
                    "Outbox 정리 트랜잭션의 삭제 건수는 null일 수 없습니다."
            );
            total += count;
            if (count < batchSize) {
                break;
            }
        }
        if (total > 0) {
            log.info(
                    "Outbox 이벤트 정리 완료 - count={}, threshold={}",
                    total,
                    threshold
            );
        }
        return total;
    }
}
