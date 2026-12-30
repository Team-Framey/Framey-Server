package framey.messaging.infrastructure.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackgroundTraceIdTest {

    @AfterEach
    void cleanUp() {
        MDC.clear();
    }

    @DisplayName("백그라운드 TraceId를 생성하고 이전 값이 없으면 종료 시 제거한다")
    @Test
    void generatesIdAndRemovesItWhenNoPreviousTraceExists() {
        MDC.put("tenant", "one");
        try (var ignored = BackgroundTraceId.open("relay")) {
            assertThat(MDC.get("traceId")).matches("relay-[0-9a-f]{8}");
        }
        assertThat(MDC.get("traceId")).isNull();
        assertThat(MDC.get("tenant")).isEqualTo("one");
    }

    @DisplayName("중첩된 백그라운드 TraceId 범위를 닫으면 이전 값을 복원한다")
    @Test
    void nestedScopesRestoreTheirPreviousTraceIds() {
        MDC.put("traceId", "request");
        try (var ignored = BackgroundTraceId.open("outer")) {
            final String outer = MDC.get("traceId");
            try (var inner = BackgroundTraceId.open("inner")) {
                assertThat(MDC.get("traceId")).matches("inner-[0-9a-f]{8}");
            }
            assertThat(MDC.get("traceId")).isEqualTo(outer);
        }
        assertThat(MDC.get("traceId")).isEqualTo("request");
    }

    @DisplayName("백그라운드 작업이 실패해도 이전 TraceId를 복원한다")
    @Test
    void restoresPreviousTraceWhenTaskFails() {
        MDC.put("traceId", "request");

        assertThatThrownBy(() -> {
            try (var ignored = BackgroundTraceId.open("failure")) {
                throw new IllegalStateException("boom");
            }
        }).isInstanceOf(IllegalStateException.class);

        assertThat(MDC.get("traceId")).isEqualTo("request");
    }
}
