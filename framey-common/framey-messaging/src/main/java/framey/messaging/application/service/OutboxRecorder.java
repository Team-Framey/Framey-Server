package framey.messaging.application.service;

import framey.messaging.application.event.OutboxRecordedEvent;
import framey.messaging.application.port.out.JsonPayloadSerializer;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.domain.model.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@RequiredArgsConstructor
public class OutboxRecorder {

    private final OutboxEventRepository repository;
    private final JsonPayloadSerializer serializer;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(
            final UUID eventId,
            final String routingKey,
            final Object payload
    ) {
        final String serializedPayload = serializer.serialize(payload);

        final OutboxEvent event = OutboxEvent.create(
                eventId,
                routingKey,
                serializedPayload,
                Instant.now()
        );

        final OutboxEvent saved = repository.save(event);
        eventPublisher.publishEvent(
                new OutboxRecordedEvent(saved.getId())
        );
    }
}
