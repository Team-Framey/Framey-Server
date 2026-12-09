package framey.messaging.config.rabbit;

import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.infrastructure.rabbit.factory.RabbitEventMessageFactory;
import framey.messaging.infrastructure.rabbit.publisher.RabbitMessagePublisher;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static framey.messaging.infrastructure.rabbit.constant.RabbitMessagingConstants.EVENTS_EXCHANGE;

@Configuration(proxyBeanMethods = false)
public class RabbitMessagingConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "frameyEventsExchange")
    public TopicExchange frameyEventsExchange() {
        return ExchangeBuilder
                .topicExchange(EVENTS_EXCHANGE)
                .durable(true)
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public RabbitEventMessageFactory rabbitEventMessageFactory() {
        return new RabbitEventMessageFactory();
    }

    @Bean
    @ConditionalOnMissingBean
    public MessagePublisher messagePublisher(
            final RabbitTemplate rabbitTemplate,
            final RabbitEventMessageFactory messageFactory,
            final MessagingProperties properties
    ) {
        return new RabbitMessagePublisher(
                rabbitTemplate,
                messageFactory,
                properties.rabbit().confirmTimeout()
        );
    }
}
