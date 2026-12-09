package framey.messaging.config;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.infrastructure.scheduler.OutboxCleanupScheduler;
import framey.messaging.infrastructure.scheduler.OutboxRelayScheduler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@Configuration(proxyBeanMethods = false)
public class OutboxSchedulingConfiguration {

    @Bean
    public OutboxRelayScheduler outboxRelayScheduler(
            final OutboxRelay relay,
            final MessagingProperties properties
    ) {
        return new OutboxRelayScheduler(
                relay,
                properties.outbox().relay().batchSize()
        );
    }

    @Bean
    public OutboxCleanupScheduler outboxCleanupScheduler(
            final OutboxCleaner cleaner,
            final MessagingProperties properties
    ) {
        final MessagingProperties.Cleanup cleanup =
                properties.outbox().cleanup();

        return new OutboxCleanupScheduler(
                cleaner,
                cleanup.retention(),
                cleanup.batchSize(),
                cleanup.maxBatches()
        );
    }
}
