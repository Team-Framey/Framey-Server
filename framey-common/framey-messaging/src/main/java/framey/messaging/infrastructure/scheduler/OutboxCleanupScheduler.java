package framey.messaging.infrastructure.scheduler;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.infrastructure.logging.BackgroundTraceId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

@Slf4j
@RequiredArgsConstructor
public class OutboxCleanupScheduler {

    private final OutboxCleaner cleaner;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatches;

    @Scheduled(
            scheduler = "outboxTaskScheduler",
            initialDelayString = "${framey.messaging.outbox.cleanup.initial-delay:60s}",
            fixedDelayString = "${framey.messaging.outbox.cleanup.fixed-delay:1h}"
    )
    public void cleanUp() {
        try (var ignored = BackgroundTraceId.open("outbox-cleanup")) {
            try {
                cleaner.cleanUp(retention, batchSize, maxBatches);
            } catch (RuntimeException e) {
                log.error("Outbox 정리 실행 실패", e);
            }
        }
    }
}
