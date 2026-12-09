package framey.messaging.config;

import framey.messaging.application.port.out.JsonPayloadSerializer;
import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxPublisher;
import framey.messaging.application.service.OutboxRecorder;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.config.outbox.OutboxExecutorConfiguration;
import framey.messaging.config.outbox.OutboxPersistenceConfiguration;
import framey.messaging.config.outbox.OutboxSchedulingConfiguration;
import framey.messaging.config.outbox.OutboxTransactionConfiguration;
import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.config.rabbit.RabbitMessagingConfiguration;
import framey.messaging.infrastructure.event.OutboxAfterCommitListener;
import framey.messaging.infrastructure.serializer.JacksonJsonPayloadSerializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@AutoConfiguration
@AutoConfigurationPackage(basePackages = "framey.messaging")
@EnableConfigurationProperties(MessagingProperties.class)
@Import({
        OutboxPersistenceConfiguration.class,
        OutboxTransactionConfiguration.class,
        OutboxExecutorConfiguration.class,
        OutboxSchedulingConfiguration.class,
        RabbitMessagingConfiguration.class
})
public class MessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JsonPayloadSerializer jsonPayloadSerializer(
            final ObjectMapper objectMapper
    ) {
        return new JacksonJsonPayloadSerializer(objectMapper);
    }

    @Bean
    public OutboxRecorder outboxRecorder(
            final OutboxEventRepository repository,
            final JsonPayloadSerializer serializer,
            final ApplicationEventPublisher eventPublisher
    ) {
        return new OutboxRecorder(
                repository,
                serializer,
                eventPublisher
        );
    }

    @Bean
    public OutboxPublisher outboxPublisher(
            final OutboxEventRepository repository,
            final MessagePublisher messagePublisher,
            @Qualifier("outboxTransactionTemplate")
            final TransactionTemplate transactionTemplate,
            final MessagingProperties properties
    ) {
        return new OutboxPublisher(
                repository,
                messagePublisher,
                transactionTemplate,
                properties.outbox().publishLease()
        );
    }

    @Bean
    public OutboxRelay outboxRelay(
            final OutboxEventRepository repository,
            final OutboxPublisher publisher
    ) {
        return new OutboxRelay(
                repository,
                publisher
        );
    }

    @Bean
    public OutboxAfterCommitListener outboxAfterCommitListener(
            final OutboxPublisher publisher,
            @Qualifier("outboxTaskExecutor")
            final AsyncTaskExecutor executor
    ) {
        return new OutboxAfterCommitListener(
                publisher,
                executor
        );
    }

    @Bean
    public OutboxCleaner outboxCleaner(
            final OutboxEventRepository repository,
            @Qualifier("outboxTransactionTemplate")
            final TransactionTemplate transactionTemplate
    ) {
        return new OutboxCleaner(
                repository,
                transactionTemplate
        );
    }
}
