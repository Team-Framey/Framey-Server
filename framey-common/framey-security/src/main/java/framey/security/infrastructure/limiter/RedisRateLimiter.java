package framey.security.infrastructure.limiter;

import framey.security.application.port.out.limiter.RateLimiter;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.data.redis.serializer.SerializationException;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;

@Slf4j
@RequiredArgsConstructor
public class RedisRateLimiter implements RateLimiter {

    private static final String SCRIPT_PATH = "redis/fixed-window-rate-limit.lua";
    private static final long REQUEST_ALLOWED = 0L;

    private static final RedisScript<Long> FIXED_WINDOW_SCRIPT =
            RedisScript.of(new ClassPathResource(SCRIPT_PATH), Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public OptionalLong acquire(final String key, final int limit, final Duration window) {
        validateArguments(key, limit, window);

        final long windowMillis = toWindowMillis(window);
        final long retryAfterSeconds = executeFixedWindow(key, limit, windowMillis);

        return retryAfterSeconds == REQUEST_ALLOWED
                ? OptionalLong.empty()
                : OptionalLong.of(retryAfterSeconds);
    }

    private long executeFixedWindow(final String key, final int limit, final long windowMillis) {
        try {
            final Long result = redisTemplate.execute(
                    FIXED_WINDOW_SCRIPT,
                    List.of(key),
                    Integer.toString(limit),
                    Long.toString(windowMillis)
            );

            return validateResult(result);
        } catch (DataAccessException | SerializationException | IllegalStateException e) {
            log.warn("Redis 요청 횟수 확인에 실패했습니다.", e);
            throw serviceUnavailable();
        }
    }

    private static long validateResult(final Long result) {
        if (result == null || result < REQUEST_ALLOWED) {
            log.warn("Redis 요청 제한 결과가 올바르지 않습니다. result={}", result);
            throw serviceUnavailable();
        }

        return result;
    }

    private static void validateArguments(final String key, final int limit, final Duration window) {
        if (key == null || key.isBlank() || limit < 1 || window == null) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
        }
    }

    private static long toWindowMillis(final Duration window) {
        try {
            final long millis = window.toMillis();
            final long maxWindowMillis = Long.MAX_VALUE - System.currentTimeMillis();

            if (millis < 1 || millis >= maxWindowMillis) {
                throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
            }

            return millis;
        } catch (ArithmeticException e) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage(), e);
        }
    }

    private static BusinessException serviceUnavailable() {
        return new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
    }
}
