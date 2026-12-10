package framey.messaging.application.service;

import framey.messaging.application.dto.ClaimedOutboxMessage;
import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.port.out.dto.PublishResult;
import framey.messaging.domain.model.OutboxEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@RequiredArgsConstructor
public class OutboxPublisher {

    private final OutboxEventRepository repository;
    private final MessagePublisher messagePublisher;
    private final TransactionOperations transaction;
    private final Duration publishLease;

    public void publish(final Long outboxId) {
        final Optional<ClaimedOutboxMessage> claimed =
                Objects.requireNonNull(
                        transaction.execute(status -> claim(outboxId)),
                        "Outbox 선점 트랜잭션의 반환값은 null일 수 없습니다."
                );

        claimed.ifPresent(message -> {
            //선점 트랜잭션 종료 후 메시지 발행
            final PublishResult result = send(message);
            transaction.executeWithoutResult(
                    status -> complete(message, result)
            );
        });
    }

    private Optional<ClaimedOutboxMessage> claim(final Long outboxId) {
        final Instant now = Instant.now();

        return repository.findDueByIdForUpdate(outboxId, now)
                .map(event -> {
                    event.claim(
                            UUID.randomUUID(),
                            now.plus(publishLease)
                    );

                    return ClaimedOutboxMessage.from(event);
                });
    }

    // 메시지 발행 및 예외 발생 시 실패 결과 반환
    private PublishResult send(final ClaimedOutboxMessage message) {
        try {
            return messagePublisher.publish(
                    message.eventId(),
                    message.routingKey(),
                    message.payload()
            );
        } catch (RuntimeException e) {
            log.error(
                    "Outbox 메시지 발행 중 예기치 못한 오류 발생 - eventId={}",
                    message.eventId(),
                    e
            );

            return PublishResult.failed(e.toString());
        }
    }

    private void complete(
            final ClaimedOutboxMessage message,
            final PublishResult result
    ) {
        repository.findClaimedByIdForUpdate(
                        message.outboxId(),
                        message.claimToken()
                )
                .ifPresentOrElse(
                        event -> apply(event, result),
                        () -> log.warn(
                                "Outbox 선점 소유권이 유효하지 않아 결과를 반영하지 않음 - eventId={}",
                                message.eventId()
                        )
                );
    }

    private void apply(
            final OutboxEvent event,
            final PublishResult result
    ) {
        final Instant now = Instant.now();

        if (result.success()) {
            event.markPublished(now);
            return;
        }

        event.markFailed(result.error(), now);

        if (event.isFailed()) {
            log.error(
                    "[OUTBOX_FAILED] Outbox 메시지 최종 발행 실패 - eventId={}, routingKey={}, retryCount={}, error={}",
                    event.getEventId(),
                    event.getRoutingKey(),
                    event.getRetryCount(),
                    result.error()
            );
            return;
        }

        log.warn(
                "Outbox 메시지 재시도 예정 - eventId={}, retryCount={}, nextRetryAt={}, error={}",
                event.getEventId(),
                event.getRetryCount(),
                event.getNextRetryAt(),
                result.error()
        );
    }
}
