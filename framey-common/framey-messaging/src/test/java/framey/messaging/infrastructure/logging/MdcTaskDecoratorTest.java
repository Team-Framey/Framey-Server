package framey.messaging.infrastructure.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MdcTaskDecoratorTest {

    private final MdcTaskDecorator decorator = new MdcTaskDecorator();

    @AfterEach
    void cleanUp() {
        MDC.clear();
    }

    @DisplayName("호출 시점의 MDC를 다른 스레드로 전파하고 작업 후 정리한다")
    @Test
    void capturesCallerContextAndClearsReusedWorkerAfterTask() throws Exception {
        MDC.setContextMap(Map.of(
                "traceId",
                "caller",
                "tenant",
                "one"
        ));
        final Thread caller = Thread.currentThread();
        final Runnable task = decorator.decorate(() -> {
            assertThat(Thread.currentThread()).isNotSameAs(caller);
            assertThat(MDC.getCopyOfContextMap()).containsExactlyInAnyOrderEntriesOf(
                    Map.of(
                            "traceId",
                            "caller",
                            "tenant",
                            "one"
                    ));
            MDC.put("task-only", "value");
        });
        MDC.put("traceId", "changed-after-decoration");
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(task).get(5, TimeUnit.SECONDS);

            assertThat(worker.submit(MDC::getCopyOfContextMap).get(5, TimeUnit.SECONDS)).isNullOrEmpty();
        }
        assertThat(MDC.get("traceId")).isEqualTo("changed-after-decoration");
        assertThat(MDC.get("task-only")).isNull();
    }

    @DisplayName("작업이 실패해도 작업 스레드의 기존 MDC를 복원한다")
    @Test
    void restoresExistingWorkerContextEvenAfterFailure() throws Exception {
        MDC.put("traceId", "caller");
        final var failure = new IllegalStateException("boom");
        final Runnable task = decorator.decorate(() -> {
            assertThat(MDC.get("traceId")).isEqualTo("caller");
            MDC.clear();
            throw failure;
        });
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(() -> {
                MDC.setContextMap(Map.of(
                        "traceId",
                        "worker",
                        "worker-only",
                        "value"
                ));
                try {
                    assertThatThrownBy(task::run).isSameAs(failure);
                    assertThat(MDC.getCopyOfContextMap()).containsExactlyInAnyOrderEntriesOf(
                            Map.of(
                                    "traceId",
                                    "worker",
                                    "worker-only",
                                    "value"
                            ));
                } finally {
                    MDC.clear();
                }
            }).get(5, TimeUnit.SECONDS);
        }
    }

    @DisplayName("호출자 MDC가 없으면 작업에 작업 스레드의 기존 MDC를 노출하지 않는다")
    @Test
    void absentCallerContextDoesNotLeakWorkerContextIntoTask() throws Exception {
        final Runnable task = decorator.decorate(() -> assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty());
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(() -> {
                MDC.put("traceId", "worker");
                try {
                    task.run();

                    assertThat(MDC.get("traceId")).isEqualTo("worker");
                } finally {
                    MDC.clear();
                }
            }).get(5, TimeUnit.SECONDS);
        }
    }
}
