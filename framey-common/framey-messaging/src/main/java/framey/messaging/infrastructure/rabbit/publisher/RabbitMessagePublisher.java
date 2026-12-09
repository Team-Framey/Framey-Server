package framey.messaging.infrastructure.rabbit;

import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.PublishResult;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class RabbitMessagePublisher implements MessagePublisher {

    public static final String EVENTS_EXCHANGE = "framey.events";

    private static final Duration DEFAULT_CONFIRM_TIMEOUT = Duration.ofSeconds(5);

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    public RabbitMessagePublisher(RabbitTemplate rabbitTemplate) {
        this(rabbitTemplate, DEFAULT_CONFIRM_TIMEOUT);
    }

    public RabbitMessagePublisher(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    @Override
    public PublishResult publish(
            UUID eventId,
            String routingKey,
            String payload
    ) {
        Message message = createMessage(eventId, routingKey, payload);
        CorrelationData correlation = new CorrelationData(eventId.toString());

        try {
            rabbitTemplate.send(EVENTS_EXCHANGE, routingKey, message, correlation);
        } catch (AmqpException e) {
            return PublishResult.failed(describe(e));
        }

        return correlation.getFuture()
                .orTimeout(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS)
                .handle((confirm, error) -> toResult(correlation, confirm, error))
                .join();
    }

    private PublishResult toResult(
            CorrelationData correlation,
            CorrelationData.Confirm confirm,
            Throwable error
    ) {
        if (error != null) {
            return PublishResult.failed(describe(error));
        }

        if (!confirm.ack()) {
            return PublishResult.failed("broker nack: " + confirm.reason());
        }

        if (correlation.getReturned() != null) {
            return PublishResult.failed("returned: " + correlation.getReturned().getReplyText());
        }

        return PublishResult.succeeded();
    }

    private String describe(Throwable error) {
        return error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
    }

    private Message createMessage(
            UUID eventId,
            String routingKey,
            String payload
    ) {
        return MessageBuilder
                .withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(eventId.toString())
                .setHeader("eventType", routingKey)
                .build();
    }
}
