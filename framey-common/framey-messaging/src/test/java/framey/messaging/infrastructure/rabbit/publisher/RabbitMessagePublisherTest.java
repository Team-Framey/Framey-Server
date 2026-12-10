package framey.messaging.infrastructure.rabbit.publisher;

import framey.messaging.application.port.out.dto.PublishResult;
import framey.messaging.infrastructure.rabbit.factory.RabbitEventMessageFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;

import static framey.messaging.infrastructure.rabbit.constant.RabbitMessagingConstants.EVENTS_EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RabbitMessagePublisherTest {

    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final String EXCHANGE = EVENTS_EXCHANGE;

    private static final String ROUTING_KEY = "member.created";
    private static final String PAYLOAD = "{\"memberId\":1}";

    private static final Duration CONFIRM_TIMEOUT = Duration.ofMillis(200);

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);

    private final RabbitMessagePublisher publisher = new RabbitMessagePublisher(
            rabbitTemplate,
            new RabbitEventMessageFactory(),
            CONFIRM_TIMEOUT
    );

    @Test
    @DisplayName("브로커로부터 ACK를 받으면 발행에 성공한다")
    void succeedsWhenAckReceived() {
        givenConfirm(true, null);

        final PublishResult result = publish();

        assertThat(result.success()).isTrue();
        assertThat(result.error()).isNull();
    }

    @Test
    @DisplayName("브로커로부터 NACK를 받으면 발행에 실패한다")
    void failsWhenNackReceived() {
        givenConfirm(false, "rejected");

        final PublishResult result = publish();

        assertThat(result.success()).isFalse();
        assertThat(result.error()).isEqualTo("broker nack: rejected");
    }

    @Test
    @DisplayName("NACK 사유가 없어도 발행 실패로 처리한다")
    void failsWhenNackHasNoReason() {
        givenConfirm(false, null);

        final PublishResult result = publish();

        assertThat(result.success()).isFalse();
        assertThat(result.error()).startsWith("broker nack");
    }

    @Test
    @DisplayName("ACK를 받아도 메시지가 반환되면 발행에 실패한다")
    void failsWhenMessageReturned() {
        givenSend(correlation -> {
            correlation.setReturned(new ReturnedMessage(
                    mock(Message.class),
                    312,
                    "NO_ROUTE",
                    EXCHANGE,
                    ROUTING_KEY
            ));

            correlation.getFuture()
                    .complete(new CorrelationData.Confirm(true, null));
        });

        final PublishResult result = publish();

        assertThat(result.success()).isFalse();
        assertThat(result.error()).isEqualTo("returned: NO_ROUTE");
    }

    @Test
    @DisplayName("제한 시간 내 Confirm을 받지 못하면 발행에 실패한다")
    void failsWhenConfirmTimesOut() {
        givenSend(correlation -> { });

        final PublishResult result = publish();

        assertThat(result.success()).isFalse();
        assertThat(result.error()).isNotBlank();
    }

    @Test
    @DisplayName("메시지 전송 중 AMQP 예외가 발생하면 발행에 실패한다")
    void failsWhenSendThrowsException() {
        doThrow(new AmqpConnectException(
                new IOException("connection refused")
        )).when(rabbitTemplate).send(
                eq(EXCHANGE),
                eq(ROUTING_KEY),
                any(Message.class),
                any(CorrelationData.class)
        );

        final PublishResult result = publish();

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("connection refused");
    }

    @Test
    @DisplayName("메시지 ID에는 이벤트 ID를, Correlation ID에는 발행 시도별 고유 ID를 사용한다")
    void usesEventIdForMessageAndUniqueCorrelation() {
        givenConfirm(true, null);

        publish();

        final ArgumentCaptor<Message> messageCaptor =
                ArgumentCaptor.forClass(Message.class);

        final ArgumentCaptor<CorrelationData> correlationCaptor =
                ArgumentCaptor.forClass(CorrelationData.class);

        verify(rabbitTemplate).send(
                eq(EXCHANGE),
                eq(ROUTING_KEY),
                messageCaptor.capture(),
                correlationCaptor.capture()
        );

        assertThat(messageCaptor.getValue()
                .getMessageProperties().getMessageId())
                .isEqualTo(EVENT_ID.toString());

        assertThat(correlationCaptor.getValue().getId())
                .isNotBlank()
                .isNotEqualTo(EVENT_ID.toString());
    }

    @Test
    @DisplayName("JSON 메시지를 영속 메시지로 발행한다")
    void publishesPersistentJsonMessage() {
        givenConfirm(true, null);

        publish();

        final ArgumentCaptor<Message> captor =
                ArgumentCaptor.forClass(Message.class);

        verify(rabbitTemplate).send(
                eq(EXCHANGE),
                eq(ROUTING_KEY),
                captor.capture(),
                any(CorrelationData.class)
        );

        final Message message = captor.getValue();
        final MessageProperties properties = message.getMessageProperties();

        assertThat(new String(message.getBody(), StandardCharsets.UTF_8))
                .isEqualTo(PAYLOAD);

        assertThat(properties.getContentType())
                .isEqualTo(MessageProperties.CONTENT_TYPE_JSON);

        assertThat(properties.getContentEncoding())
                .isEqualTo(StandardCharsets.UTF_8.name());

        assertThat(properties.getDeliveryMode())
                .isEqualTo(MessageDeliveryMode.PERSISTENT);

        assertThat(properties.getHeaders())
                .containsEntry("eventType", ROUTING_KEY);
    }

    private PublishResult publish() {
        return publisher.publish(EVENT_ID, ROUTING_KEY, PAYLOAD);
    }

    private void givenConfirm(final boolean ack, final String reason) {
        givenSend(correlation -> correlation.getFuture()
                .complete(new CorrelationData.Confirm(ack, reason)));
    }

    private void givenSend(final Consumer<CorrelationData> reaction) {
        doAnswer(invocation -> {
            reaction.accept(invocation.getArgument(3));
            return null;
        }).when(rabbitTemplate).send(
                eq(EXCHANGE),
                eq(ROUTING_KEY),
                any(Message.class),
                any(CorrelationData.class)
        );
    }
}
