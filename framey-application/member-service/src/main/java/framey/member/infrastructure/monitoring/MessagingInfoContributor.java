package framey.member.infrastructure.monitoring;

import framey.messaging.config.properties.MessagingProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class MessagingInfoContributor implements InfoContributor {
    private final MessagingProperties properties;
    private final Environment environment;

    @Override
    public void contribute(final Info.Builder builder) {
        var executor = properties.executor();
        var outbox = properties.outbox();
        var relay = outbox.relay();
        var cleanup = outbox.cleanup();
        builder.withDetail("frameyMessaging", Map.of(
            "publisherConfirmType", environment.getProperty("spring.rabbitmq.publisher-confirm-type", "none"),
            "publisherReturns", environment.getProperty("spring.rabbitmq.publisher-returns", Boolean.class, false),
            "mandatory", environment.getProperty("spring.rabbitmq.template.mandatory", Boolean.class, false),
            "confirmTimeoutMillis", properties.rabbit().confirmTimeout().toMillis(),
            "executor", Map.of(
                    "corePoolSize", executor.corePoolSize(),
                    "maxPoolSize", executor.maxPoolSize(),
                    "queueCapacity", executor.queueCapacity(),
                    "awaitTerminationMillis", executor.awaitTermination().toMillis()),
            "publishLeaseMillis", outbox.publishLease().toMillis(),
            "schedulingEnabled", environment.getProperty(
                    "framey.messaging.outbox.scheduling.enabled", Boolean.class, true),
            "relay", Map.of(
                    "initialDelayMillis", relay.initialDelay().toMillis(),
                    "fixedDelayMillis", relay.fixedDelay().toMillis(),
                    "batchSize", relay.batchSize()),
            "cleanup", Map.of(
                    "initialDelayMillis", cleanup.initialDelay().toMillis(),
                    "fixedDelayMillis", cleanup.fixedDelay().toMillis(),
                    "retentionMillis", cleanup.retention().toMillis(),
                    "batchSize", cleanup.batchSize(),
                    "maxBatches", cleanup.maxBatches())));
    }
}
