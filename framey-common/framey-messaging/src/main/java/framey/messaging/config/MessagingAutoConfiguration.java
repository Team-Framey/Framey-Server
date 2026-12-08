package framey.messaging.config;

import framey.messaging.application.port.out.JsonPayloadSerializer;
import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxPublisher;
import framey.messaging.application.service.OutboxRecorder;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.domain.model.OutboxEvent;
import framey.messaging.infrastructure.event.OutboxAfterCommitListener;
import framey.messaging.infrastructure.persistence.OutboxEventJpaRepository;
import framey.messaging.infrastructure.persistence.OutboxEventRepositoryAdapter;
import framey.messaging.infrastructure.rabbit.RabbitMessagePublisher;
import framey.messaging.infrastructure.serializer.JacksonJsonPayloadSerializer;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@AutoConfiguration
@AutoConfigurationPackage(basePackageClasses = OutboxEvent.class)
@EnableJpaRepositories(basePackages = "framey.messaging.infrastructure.persistence")
@Import(OutboxSchedulingConfiguration.class)
public class MessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "frameyEventsExchange")
    public TopicExchange frameyEventsExchange() {
        return ExchangeBuilder
                .topicExchange(RabbitMessagePublisher.EVENTS_EXCHANGE)
                .durable(true)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public JsonPayloadSerializer jsonPayloadSerializer(
            final ObjectMapper objectMapper
    ) {
        return new JacksonJsonPayloadSerializer(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public OutboxEventRepository outboxEventRepository(
            final OutboxEventJpaRepository jpaRepository
    ) {
        return new OutboxEventRepositoryAdapter(jpaRepository);
    }

    @Bean
    @ConditionalOnMissingBean
    public MessagePublisher messagePublisher(
            final RabbitTemplate rabbitTemplate
    ) {
        return new RabbitMessagePublisher(rabbitTemplate);
    }

    @Bean
    public OutboxRecorder outboxRecorder(
            final OutboxEventRepository repository,
            final JsonPayloadSerializer serializer,
            final ApplicationEventPublisher eventPublisher
    ) {
        return new OutboxRecorder(repository, serializer, eventPublisher);
    }

    @Bean
    public OutboxPublisher outboxPublisher(
            final OutboxEventRepository repository,
            final MessagePublisher messagePublisher,
            final PlatformTransactionManager transactionManager
    ) {
        return new OutboxPublisher(
                repository,
                messagePublisher,
                requiresNew(transactionManager)
        );
    }

    @Bean
    public OutboxRelay outboxRelay(
            final OutboxEventRepository repository,
            final OutboxPublisher publisher
    ) {
        return new OutboxRelay(repository, publisher);
    }

    @Bean
    public OutboxAfterCommitListener outboxAfterCommitListener(
            final OutboxPublisher publisher
    ) {
        return new OutboxAfterCommitListener(publisher);
    }

    @Bean
    public OutboxCleaner outboxCleaner(
            final OutboxEventRepository repository,
            final PlatformTransactionManager transactionManager
    ) {
        return new OutboxCleaner(
                repository,
                requiresNew(transactionManager)
        );
    }

    private static TransactionTemplate requiresNew(
            final PlatformTransactionManager transactionManager
    ) {
        final TransactionTemplate template =
                new TransactionTemplate(transactionManager);

        template.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );

        return template;
    }
}
