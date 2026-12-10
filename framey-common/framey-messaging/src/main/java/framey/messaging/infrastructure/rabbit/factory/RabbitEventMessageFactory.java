package framey.messaging.infrastructure.rabbit.factory;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static framey.messaging.infrastructure.rabbit.constant.RabbitMessagingConstants.EVENT_TYPE_HEADER;

public class RabbitEventMessageFactory {

    public Message create(
            final UUID eventId,
            final String routingKey,
            final String payload
    ) {
        return MessageBuilder
                .withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(eventId.toString())
                .setHeader(EVENT_TYPE_HEADER, routingKey)
                .build();
    }
}
