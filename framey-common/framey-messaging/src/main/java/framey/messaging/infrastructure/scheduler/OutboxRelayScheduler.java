package framey.messaging.infrastructure.scheduler;

import framey.messaging.application.service.OutboxRelay;
import framey.messaging.infrastructure.logging.BackgroundTraceId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
public class OutboxRelayScheduler {

    private final OutboxRelay relay;
    private final int batchSize;

    @Scheduled(
            scheduler = "outboxTaskScheduler",
            initialDelayString = "${framey.messaging.outbox.relay.initial-delay:10s}",
            fixedDelayString = "${framey.messaging.outbox.relay.fixed-delay:5s}"
    )
    public void relay() {
        try (var ignored = BackgroundTraceId.open("outbox-relay")) {
            try {
                relay.relay(batchSize);
            } catch (RuntimeException e) {
                log.error("Outbox Relay 실행 실패", e);
            }
        }
    }
}
