package framey.messaging.infrastructure.rabbit.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RabbitMessagingConstants {

    public static final String EVENTS_EXCHANGE = "framey.events";

    public static final String EVENT_TYPE_HEADER = "eventType";
}
