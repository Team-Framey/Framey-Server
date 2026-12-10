package framey.messaging.infrastructure.event;

import framey.messaging.application.event.OutboxRecordedEvent;
import framey.messaging.application.service.OutboxPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@RequiredArgsConstructor
public class OutboxAfterCommitListener {

    private final OutboxPublisher publisher;
    private final AsyncTaskExecutor executor;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(final OutboxRecordedEvent event) {
        try {
            executor.submitCompletable(() -> publisher.publish(event.outboxId()))
                    .exceptionally(error -> {
                        log.error("Outbox 즉시 발행 실패 - Relay 에서 재처리 예정, id={}", event.outboxId(), error);
                        return null;
                    });
        } catch (TaskRejectedException e) {
            log.warn("Outbox 즉시 발행 작업 거부(스레드풀 포화) - Relay 에서 재처리 예정, id={}", event.outboxId());
        }
    }
}
