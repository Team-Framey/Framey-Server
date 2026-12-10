package framey.messaging.infrastructure.rabbit.publisher;

import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.dto.PublishResult;
import framey.messaging.infrastructure.rabbit.factory.RabbitEventMessageFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static framey.messaging.infrastructure.rabbit.constant.RabbitMessagingConstants.EVENTS_EXCHANGE;

@RequiredArgsConstructor
public class RabbitMessagePublisher implements MessagePublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RabbitEventMessageFactory messageFactory;
    private final Duration confirmTimeout;

    @Override
    public PublishResult publish(
            final UUID eventId,
            final String routingKey,
            final String payload
    ) {
        final Message message = messageFactory.create(
                eventId,
                routingKey,
                payload
        );

        final CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        try {
            rabbitTemplate.send(
                    EVENTS_EXCHANGE,
                    routingKey,
                    message,
                    correlation
            );
        } catch (AmqpException e) {
            return PublishResult.failed(describe(e));
        }

        return correlation.getFuture()
                .copy()
                .orTimeout(
                        confirmTimeout.toMillis(),
                        TimeUnit.MILLISECONDS
                )
                .handle(
                        (confirm, error)
                                -> toResult(correlation, confirm, error)
                )
                .join();
    }

    private PublishResult toResult(
            final CorrelationData correlation,
            final CorrelationData.Confirm confirm,
            final Throwable error
    ) {
        if (error != null) {
            return PublishResult.failed(describe(error));
        }
        if (!confirm.ack()) {
            return PublishResult.failed(
                    "broker nack: " + confirm.reason()
            );
        }

        if (correlation.getReturned() != null) {
            return PublishResult.failed(
                    "returned: "
                            + correlation.getReturned().getReplyText()
            );
        }
        return PublishResult.succeeded();
    }

    private String describe(final Throwable error) {
        final String message = error.getMessage();

        return message != null && !message.isBlank()
                ? message
                : error.getClass().getSimpleName();
    }
}
