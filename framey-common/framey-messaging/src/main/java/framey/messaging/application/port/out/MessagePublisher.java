package framey.messaging.application.port.out;

import framey.messaging.application.port.out.dto.PublishResult;

import java.util.UUID;

// 외부 메시지 브로커에 이벤트를 발행하기 위한 출력 포트
public interface MessagePublisher {

    PublishResult publish(
            UUID eventId,
            String routingKey,
            String payload
    );
}
