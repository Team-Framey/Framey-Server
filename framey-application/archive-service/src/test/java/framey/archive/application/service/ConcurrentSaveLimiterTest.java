package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ConcurrentSaveLimiterTest {

    private final ConcurrentSaveLimiter limiter = new ConcurrentSaveLimiter(1);

    @Test
    @DisplayName("동시에 처리하는 저장이 한도를 넘으면 기다리지 않고 503 CM-007로 거부한다")
    void rejectsOverLimit() {
        final String outer = limiter.run(() -> {
            assertThatThrownBy(() -> limiter.run(() -> "inner"))
                    .isInstanceOfSatisfying(BusinessException.class, e ->
                            assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
            return "outer";
        });

        assertThat(outer).isEqualTo("outer");
    }

    @Test
    @DisplayName("저장이 실패해도 자리를 돌려줘 다음 저장을 받는다")
    void releasesAfterFailure() {
        assertThatThrownBy(() -> limiter.run(() -> {
            throw new IllegalStateException("failed");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(limiter.run(() -> "next")).isEqualTo("next");
    }
}
