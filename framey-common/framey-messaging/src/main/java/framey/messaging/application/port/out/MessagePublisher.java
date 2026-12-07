package framey.messaging.application.port.out;

import java.util.UUID;

public interface MessagePublisher {

    PublishResult publish(UUID eventId, String routingKey, String payload);
}
