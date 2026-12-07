package framey.messaging.config;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.infrastructure.scheduler.OutboxCleanupScheduler;
import framey.messaging.infrastructure.scheduler.OutboxRelayScheduler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        prefix = "framey.outbox.scheduling",
        name = "enabled",
        matchIfMissing = true
)
public class OutboxSchedulingConfiguration {

    private static final int RELAY_BATCH_SIZE = 100;

    private static final Duration CLEANUP_RETENTION = Duration.ofDays(7);
    private static final int CLEANUP_BATCH_SIZE = 1_000;
    private static final int CLEANUP_MAX_BATCHES = 10;

    @Bean
    public OutboxRelayScheduler outboxRelayScheduler(final OutboxRelay relay) {
        return new OutboxRelayScheduler(relay, RELAY_BATCH_SIZE);
    }

    @Bean
    public OutboxCleanupScheduler outboxCleanupScheduler(final OutboxCleaner cleaner) {
        return new OutboxCleanupScheduler(
                cleaner,
                CLEANUP_RETENTION,
                CLEANUP_BATCH_SIZE,
                CLEANUP_MAX_BATCHES
        );
    }
}
