package framey.messaging.infrastructure.scheduler;

import framey.messaging.application.service.OutboxCleaner;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

@RequiredArgsConstructor
public class OutboxCleanupScheduler {

    private static final long INITIAL_DELAY_MILLIS = 60_000L;
    private static final long FIXED_DELAY_MILLIS = 3_600_000L;

    private final OutboxCleaner cleaner;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatches;

    @Scheduled(
            initialDelay = INITIAL_DELAY_MILLIS,
            fixedDelay = FIXED_DELAY_MILLIS
    )
    public void schedule() {
        cleaner.cleanUp(retention, batchSize, maxBatches);
    }
}
