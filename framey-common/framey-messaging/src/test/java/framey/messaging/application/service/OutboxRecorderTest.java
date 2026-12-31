package framey.messaging.application.service;

import org.junit.jupiter.api.DisplayName;

import framey.messaging.application.event.OutboxRecordedEvent;
import framey.messaging.application.port.out.JsonPayloadSerializer;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.domain.model.OutboxEvent;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OutboxRecorderTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final JsonPayloadSerializer serializer = mock(JsonPayloadSerializer.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final OutboxRecorder recorder = new OutboxRecorder(repository, serializer, events);

    @DisplayName("페이로드를 직렬화한 뒤 저장하고 저장된 ID로 내부 이벤트를 발행한다")
    @Test
    void serializesBeforeSavingAndPublishesSavedId() {
        final UUID eventId = UUID.randomUUID();
        final Object payload = Map.of("value", 1);
        when(serializer.serialize(payload)).thenReturn("{\"value\":1}");
        when(repository.save(any())).thenAnswer(invocation -> {
            final OutboxEvent event = invocation.getArgument(0);
            ReflectionTestUtils.setField(event, "id", 42L);
            return event;
        });

        recorder.record(eventId, "test.created", payload);

        final var order = inOrder(serializer, repository, events);
        final var captured = ArgumentCaptor.forClass(OutboxEvent.class);
        order.verify(serializer).serialize(payload);
        order.verify(repository).save(captured.capture());
        order.verify(events).publishEvent(new OutboxRecordedEvent(42L));

        assertThat(captured.getValue().getEventId()).isEqualTo(eventId);
        assertThat(captured.getValue().getRoutingKey()).isEqualTo("test.created");
        assertThat(captured.getValue().getPayload()).isEqualTo("{\"value\":1}");
    }

    @DisplayName("직렬화에 실패하면 저장하거나 내부 이벤트를 발행하지 않는다")
    @Test
    void serializationFailureDoesNotSaveOrPublish() {
        final Object payload = new Object();
        final var failure = new IllegalArgumentException("serialization failed");
        when(serializer.serialize(payload)).thenThrow(failure);

        assertThatThrownBy(() -> recorder.record(UUID.randomUUID(), "test.created", payload))
                .isSameAs(failure);
        verifyNoInteractions(repository, events);
    }
}
