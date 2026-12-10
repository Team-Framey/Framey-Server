package framey.messaging.infrastructure.scheduler;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.infrastructure.logging.BackgroundTraceId;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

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
            cleaner.cleanUp(retention, batchSize, maxBatches);
        }
    }
}
