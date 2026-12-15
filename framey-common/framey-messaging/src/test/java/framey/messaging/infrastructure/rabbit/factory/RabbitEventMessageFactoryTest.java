package framey.messaging.infrastructure.rabbit.factory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitEventMessageFactoryTest {

    @DisplayName("메시지 ID와 이벤트 타입 및 UTF-8 페이로드 계약을 준수한다")
    @Test
    void preservesMessageContractAndUtf8Payload() {
        final UUID eventId = UUID.randomUUID();
        final String payload = "{\"name\":\"테스트\",\"schemaVersion\":1}";
        final var message = new RabbitEventMessageFactory().create(eventId, "test.created", payload);
        final var properties = message.getMessageProperties();

        assertThat(properties.getMessageId()).isEqualTo(eventId.toString());
        assertThat(properties.getHeaders()).containsEntry("eventType", "test.created");
        assertThat(properties.getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
        assertThat(properties.getContentEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
        assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(message.getBody()).isEqualTo(payload.getBytes(StandardCharsets.UTF_8));
    }
}
