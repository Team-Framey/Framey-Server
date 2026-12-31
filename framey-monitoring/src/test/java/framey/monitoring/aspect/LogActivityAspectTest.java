package framey.monitoring.aspect;

import org.junit.jupiter.api.DisplayName;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import framey.monitoring.annotation.LogActivity;

import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LogActivityAspectTest {

    private final Logger logger = (Logger)LoggerFactory.getLogger(LogActivityAspect.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>() {
        @Override
        protected void append(final ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    };
    private final ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
    private final LogActivity activity = mock(LogActivity.class);
    private final LogActivityAspect aspect = new LogActivityAspect();

    @BeforeEach
    void setUp() {
        appender.start();
        logger.addAppender(appender);
        MDC.put("traceId", "request-test");
        when(activity.value()).thenReturn("test activity");
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
        MDC.clear();
    }

    @DisplayName("원본 반환값을 유지하고 TraceId와 함께 성공 로그를 기록한다")
    @Test
    void returnsOriginalResultAndLogsSuccessWithTraceId() throws Throwable {
        final Object result = new Object();
        when(joinPoint.proceed()).thenReturn(result);

        assertThat(aspect.logActivity(joinPoint, activity)).isSameAs(result);
        verify(joinPoint).proceed();

        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(message -> message.startsWith("[START]"))
                .anyMatch(message -> message.startsWith("[SUCCESS]"))
                .noneMatch(message -> message.startsWith("[FAIL]"));

        assertThat(appender.list).allSatisfy(event ->
                assertThat(event.getMDCPropertyMap()).containsEntry("traceId", "request-test"));
    }

    @DisplayName("원본 예외를 다시 던지고 실패 로그를 한 번만 기록한다")
    @Test
    void rethrowsSameExceptionAndLogsFailureExactlyOnce() throws Throwable {
        final var failure = new IllegalStateException("boom");
        when(joinPoint.proceed()).thenThrow(failure);

        assertThatThrownBy(() -> aspect.logActivity(joinPoint, activity)).isSameAs(failure);
        verify(joinPoint).proceed();

        assertThat(appender.list).filteredOn(event -> event.getFormattedMessage().startsWith("[FAIL]"))
                .singleElement().satisfies(event -> {
                    assertThat(event.getMDCPropertyMap()).containsEntry("traceId", "request-test");
                    assertThat(event.getThrowableProxy().getMessage()).isEqualTo("boom");
                });

        assertThat(appender.list).noneMatch(event -> event.getFormattedMessage().startsWith("[SUCCESS]"));
    }
}
