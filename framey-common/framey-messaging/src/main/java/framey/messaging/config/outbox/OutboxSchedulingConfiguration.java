package framey.messaging.config.outbox;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.infrastructure.scheduler.OutboxCleanupScheduler;
import framey.messaging.infrastructure.scheduler.OutboxRelayScheduler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@EnableScheduling
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        prefix = "framey.messaging.outbox.scheduling",
        name = "enabled",
        matchIfMissing = true
)
public class OutboxSchedulingConfiguration {

    private static final int SCHEDULER_POOL_SIZE = 2;

    @Bean(defaultCandidate = false)
    public ThreadPoolTaskScheduler outboxTaskScheduler(
            final MessagingProperties properties
    ) {
        final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

        scheduler.setPoolSize(SCHEDULER_POOL_SIZE);
        scheduler.setThreadNamePrefix("outbox-scheduler-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationMillis(
                properties.executor().awaitTermination().toMillis()
        );

        return scheduler;
    }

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
        final MessagingProperties.Cleanup cleanup = properties.outbox().cleanup();

        return new OutboxCleanupScheduler(
                cleaner,
                cleanup.retention(),
                cleanup.batchSize(),
                cleanup.maxBatches()
        );
    }
}
