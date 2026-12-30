package framey.messaging.infrastructure.event;

import org.junit.jupiter.api.DisplayName;

import framey.messaging.application.event.OutboxRecordedEvent;
import framey.messaging.application.service.OutboxPublisher;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(OutboxAfterCommitListenerTest.Config.class)
@ExtendWith(OutputCaptureExtension.class)
class OutboxAfterCommitListenerTest {

    @Autowired
    private ApplicationEventPublisher events;
    @Autowired
    private OutboxPublisher publisher;
    @Autowired
    private AsyncTaskExecutor executor;
    @Autowired
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        reset(publisher, executor);
        when(executor.submitCompletable(any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });
    }

    @DisplayName("트랜잭션이 커밋된 후에만 즉시 발행한다")
    @Test
    void publishesOnlyAfterCommit() {
        transaction.executeWithoutResult(status -> {
            events.publishEvent(new OutboxRecordedEvent(1L));
            verifyNoInteractions(executor, publisher);
        });

        verify(executor).submitCompletable(any(Runnable.class));
        verify(publisher).publish(1L);
    }

    @DisplayName("트랜잭션이 롤백되면 발행하지 않는다")
    @Test
    void doesNotPublishAfterRollback() {
        transaction.executeWithoutResult(status -> {
            events.publishEvent(new OutboxRecordedEvent(1L));
            status.setRollbackOnly();
        });

        verifyNoInteractions(executor, publisher);
    }

    @DisplayName("트랜잭션 없이 발생한 내부 이벤트는 무시한다")
    @Test
    void ignoresEventsWithoutTransaction() {
        events.publishEvent(new OutboxRecordedEvent(1L));

        verifyNoInteractions(executor, publisher);
    }

    @DisplayName("스레드풀 포화는 로그만 남기고 호출자에게 전파하지 않는다")
    @Test
    void logsRejectionWithoutPropagatingToCaller(final CapturedOutput output) {
        when(executor.submitCompletable(any(Runnable.class)))
                .thenThrow(new TaskRejectedException("pool full"));

        assertThatCode(() -> transaction.executeWithoutResult(status ->
                events.publishEvent(new OutboxRecordedEvent(1L))))
                .doesNotThrowAnyException();

        assertThat(output.getOut()).contains("스레드풀 포화", "id=1");
        verifyNoInteractions(publisher);
    }

    @DisplayName("비동기 발행 실패는 로그만 남기고 호출자에게 전파하지 않는다")
    @Test
    void logsAsynchronousFailureWithoutPropagatingToCaller(final CapturedOutput output) {
        when(executor.submitCompletable(any(Runnable.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker failed")));

        assertThatCode(() -> transaction.executeWithoutResult(status ->
                events.publishEvent(new OutboxRecordedEvent(1L))))
                .doesNotThrowAnyException();

        assertThat(output.getOut()).contains("Outbox 즉시 발행 실패", "id=1", "broker failed");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Config {

        @Bean
        OutboxPublisher publisher() {
            return mock(OutboxPublisher.class);
        }

        @Bean
        AsyncTaskExecutor executor() {
            return mock(AsyncTaskExecutor.class);
        }

        @Bean
        OutboxAfterCommitListener listener(final OutboxPublisher publisher, final AsyncTaskExecutor executor) {
            return new OutboxAfterCommitListener(publisher, executor);
        }

        @Bean
        AbstractPlatformTransactionManager transactionManager() {
            return new AbstractPlatformTransactionManager() {
                @Override
                protected Object doGetTransaction() {
                    return new Object();
                }

                @Override
                protected void doBegin(final Object transaction, final TransactionDefinition definition) {
                }

                @Override
                protected void doCommit(final DefaultTransactionStatus status) {
                }

                @Override
                protected void doRollback(final DefaultTransactionStatus status) {
                }
            };
        }

        @Bean
        TransactionTemplate transaction(final AbstractPlatformTransactionManager manager) {
            return new TransactionTemplate(manager);
        }
    }
}
