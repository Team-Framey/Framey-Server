package framey.messaging.infrastructure.scheduler;

import org.junit.jupiter.api.DisplayName;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxRelay;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

class OutboxSchedulerLoggingTest {

    @AfterEach
    void cleanUp() {
        MDC.clear();
    }

    @DisplayName("Relay 실패는 TraceId 범위 안에서 한 번만 기록한다")
    @Test
    void relayFailureIsLoggedOnceBeforeTraceScopeCloses() {
        final OutboxRelay relay = mock(OutboxRelay.class);
        doAnswer(invocation -> {
            assertThat(MDC.get("traceId")).matches("outbox-relay-[0-9a-f]{8}");
            throw new IllegalStateException("boom");
        }).when(relay).relay(100);
        assertFailureLog(OutboxRelayScheduler.class, "outbox-relay", () ->
                new OutboxRelayScheduler(relay, 100).relay());
    }

    @DisplayName("정리 작업 실패는 TraceId 범위 안에서 한 번만 기록한다")
    @Test
    void cleanupFailureIsLoggedOnceBeforeTraceScopeCloses() {
        final OutboxCleaner cleaner = mock(OutboxCleaner.class);
        final Duration retention = Duration.ofDays(7);
        when(cleaner.cleanUp(retention, 100, 10)).thenAnswer(invocation -> {
            assertThat(MDC.get("traceId")).matches("outbox-cleanup-[0-9a-f]{8}");
            throw new IllegalStateException("boom");
        });
        assertFailureLog(OutboxCleanupScheduler.class, "outbox-cleanup", () ->
                new OutboxCleanupScheduler(
                        cleaner,
                        retention,
                        100,
                        10
                ).cleanUp());
    }

    private void assertFailureLog(final Class<?> type, final String prefix, final Runnable task) {
        final Logger logger = (Logger)LoggerFactory.getLogger(type);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>() {
            @Override
            protected void append(final ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                super.append(event);
            }
        };
        appender.start();
        logger.addAppender(appender);
        MDC.put("traceId", "previous");
        try {
            assertThatCode(task::run).doesNotThrowAnyException();
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getMDCPropertyMap().get("traceId")).matches(prefix + "-[0-9a-f]{8}");
                assertThat(event.getThrowableProxy().getMessage()).isEqualTo("boom");
            });

            assertThat(MDC.get("traceId")).isEqualTo("previous");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
