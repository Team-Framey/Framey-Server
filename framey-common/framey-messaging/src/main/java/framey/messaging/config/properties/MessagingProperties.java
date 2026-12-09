package framey.messaging.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "framey.messaging")
public record MessagingProperties(
        @DefaultValue Rabbit rabbit,
        @DefaultValue Executor executor,
        @DefaultValue Outbox outbox

) {
    public record Rabbit(
            @DefaultValue("5s") Duration confirmTimeout
    ) {
    }

    public record Executor(
            @DefaultValue("2") int corePoolSize,
            @DefaultValue("4") int maxPoolSize,
            @DefaultValue("100") int queueCapacity,
            @DefaultValue("30s") Duration awaitTermination

    ) {
    }

    public record Outbox(
            @DefaultValue("30s") Duration publishLease,
            @DefaultValue Relay relay,
            @DefaultValue Cleanup cleanup
    ) {
    }

    public record Relay(
            @DefaultValue("10s") Duration initialDelay,
            @DefaultValue("5s") Duration fixedDelay,
            @DefaultValue("100") int batchSize

    ) {
    }

    public record Cleanup(
            @DefaultValue("60s") Duration initialDelay,
            @DefaultValue("1h") Duration fixedDelay,
            @DefaultValue("7d") Duration retention,
            @DefaultValue("500") int batchSize,
            @DefaultValue("10") int maxBatches

    ) {
    }
}
