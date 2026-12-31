package framey.member.application.service.session;

import framey.member.config.properties.VisitorSessionProperties;
import framey.security.application.port.out.limiter.RateLimiter;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VisitorTokenIssueLimiterTest {

    private static final String KEY = "rate-limit:203.0.113.1:visitor-issue";
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private static final VisitorSessionProperties PROPERTIES =
            new VisitorSessionProperties(Duration.ofMinutes(30), 20, WINDOW);

    private final RateLimiter rateLimiter = mock(RateLimiter.class);
    private final VisitorTokenIssueLimiter limiter = new VisitorTokenIssueLimiter(rateLimiter, PROPERTIES);

    @Test
    @DisplayName("한도 안의 발급 요청은 통과한다")
    void allowsWithinLimit() {
        when(rateLimiter.acquire(KEY, 20, WINDOW)).thenReturn(OptionalLong.empty());

        assertThatCode(() -> limiter.check("203.0.113.1")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("한도를 넘으면 재시도 가능 시간을 담아 거부한다")
    void rejectsOverLimit() {
        when(rateLimiter.acquire(KEY, 20, WINDOW)).thenReturn(OptionalLong.of(42));

        assertThatThrownBy(() -> limiter.check("203.0.113.1"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.TOO_MANY_REQUESTS)
                .hasFieldOrPropertyWithValue("retryAfterSeconds", 42L);
    }
}
