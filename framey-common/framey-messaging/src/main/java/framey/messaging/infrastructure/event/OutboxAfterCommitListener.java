package framey.messaging.infrastructure.event;

import framey.messaging.application.event.OutboxRecordedEvent;
import framey.messaging.application.service.OutboxPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
public class OutboxAfterCommitListener implements DisposableBean {

    private static final int CORE_POOL_SIZE = 2;
    private static final int MAX_POOL_SIZE = 4;
    private static final int QUEUE_CAPACITY = 100;
    private static final int AWAIT_TERMINATION_SECONDS = 30;

    private final OutboxPublisher publisher;
    private final ThreadPoolTaskExecutor executor;

    public OutboxAfterCommitListener(final OutboxPublisher publisher) {
        this.publisher = publisher;
        this.executor = createExecutor();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(final OutboxRecordedEvent event) {
        executor.submitCompletable(() -> publisher.publish(event.outboxId()))
                .exceptionally(error -> {
                    log.error("Outbox 즉시 발행 실패 - Relay 에서 재처리 예정, id={}", event.outboxId(), error);
                    return null;
                });
    }

    @Override
    public void destroy() {
        executor.destroy();
    }

    private static ThreadPoolTaskExecutor createExecutor() {
        final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("outbox-");
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("Outbox 즉시 발행 작업 거부(스레드풀 포화) - Relay 에서 재처리 예정")
        );
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
        executor.initialize();
        return executor;
    }
}
