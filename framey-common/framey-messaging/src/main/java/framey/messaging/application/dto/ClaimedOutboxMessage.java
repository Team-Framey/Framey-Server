package framey.messaging.application.dto;

import framey.messaging.domain.model.OutboxEvent;

import java.util.UUID;

public record ClaimedOutboxMessage(
        Long outboxId,
        UUID eventId,
        UUID claimToken,
        String routingKey,
        String payload
) {

    public static ClaimedOutboxMessage from(final OutboxEvent event) {
        return new ClaimedOutboxMessage(
                event.getId(),
                event.getEventId(),
                event.getClaimToken(),
                event.getRoutingKey(),
                event.getPayload()
        );
    }
}
