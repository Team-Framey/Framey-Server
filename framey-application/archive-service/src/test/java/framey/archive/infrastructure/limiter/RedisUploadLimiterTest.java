package framey.archive.infrastructure.limiter;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.OptionalLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.security.application.port.out.limiter.RateLimiter;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;

class RedisUploadLimiterTest {

    private static final String MINUTE_KEY = "archive:upload-limit:minute:7";
    private static final String DAY_KEY = "archive:upload-limit:day:7";

    private final RateLimiter rateLimiter = mock(RateLimiter.class);
    private final RedisUploadLimiter limiter = new RedisUploadLimiter(rateLimiter, 10, 100);

    @Test
    @DisplayName("1분과 하루 한도를 모두 넘지 않으면 통과한다")
    void allowsWithinLimits() {
        when(rateLimiter.acquire(anyString(), anyInt(), any())).thenReturn(OptionalLong.empty());

        assertThatCode(() -> limiter.acquire(7L)).doesNotThrowAnyException();

        verify(rateLimiter).acquire(MINUTE_KEY, 10, Duration.ofMinutes(1));
        verify(rateLimiter).acquire(DAY_KEY, 100, Duration.ofDays(1));
    }

    @Test
    @DisplayName("하루 한도를 넘으면 다시 시도할 수 있는 시간과 함께 429 CM-008로 거부한다")
    void rejectsOverDailyLimit() {
        when(rateLimiter.acquire(MINUTE_KEY, 10, Duration.ofMinutes(1))).thenReturn(OptionalLong.empty());
        when(rateLimiter.acquire(DAY_KEY, 100, Duration.ofDays(1))).thenReturn(OptionalLong.of(3600));

        assertThatThrownBy(() -> limiter.acquire(7L)).asInstanceOf(type(TooManyRequestsException.class))
                .matches(e -> e.getErrorCode() == CommonErrorCode.TOO_MANY_REQUESTS)
                .matches(e -> e.getRetryAfterSeconds() == 3600);
    }

    @Test
    @DisplayName("Redis를 쓸 수 없으면 제한하지 않고 통과시키며 다시 물어보지 않는다")
    void allowsWhenRedisUnavailable() {
        when(rateLimiter.acquire(anyString(), anyInt(), any()))
                .thenThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE));

        assertThatCode(() -> limiter.acquire(7L)).doesNotThrowAnyException();

        verify(rateLimiter, times(1)).acquire(anyString(), anyInt(), any());
    }
}
