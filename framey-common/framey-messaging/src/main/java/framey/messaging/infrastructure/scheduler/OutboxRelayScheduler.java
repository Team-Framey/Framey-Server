package framey.messaging.infrastructure.scheduler;

import framey.messaging.application.service.OutboxRelay;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;

@RequiredArgsConstructor
public class OutboxRelayScheduler {

    private static final long INITIAL_DELAY_MILLIS = 10_000L;
    private static final long FIXED_DELAY_MILLIS = 5_000L;

    private final OutboxRelay relay;
    private final int batchSize;

    @Scheduled(
            initialDelay = INITIAL_DELAY_MILLIS,
            fixedDelay = FIXED_DELAY_MILLIS
    )
    public void schedule() {
        relay.relay(batchSize);
    }
}
