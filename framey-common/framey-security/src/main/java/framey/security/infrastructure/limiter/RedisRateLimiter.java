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

    private static final RedisScript<Long> FIXED_WINDOW_SCRIPT =
            RedisScript.of(new ClassPathResource("redis/fixed-window-rate-limit.lua"), Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public OptionalLong acquire(final String key, final int limit, final Duration window) {
        validateArguments(key, limit, window);

        final long windowMillis = toWindowMillis(window);
        final long retryAfterSeconds = executeFixedWindow(key, limit, windowMillis);

        return retryAfterSeconds == 0
                ? OptionalLong.empty()
                : OptionalLong.of(retryAfterSeconds);
    }

    private long executeFixedWindow(final String key, final int limit, final long windowMillis) {
        final Long retryAfterSeconds;

        try {
            retryAfterSeconds = redisTemplate.execute(
                    FIXED_WINDOW_SCRIPT,
                    List.of(key),
                    Integer.toString(limit),
                    Long.toString(windowMillis)
            );
        } catch (DataAccessException | SerializationException | IllegalStateException e) {
            log.warn("Redis 요청 횟수 확인에 실패했습니다.", e);
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }

        if (retryAfterSeconds == null || retryAfterSeconds < 0) {
            log.warn("Redis 요청 제한 결과가 올바르지 않습니다. result={}", retryAfterSeconds);
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }

        return retryAfterSeconds;
    }

    private static void validateArguments(
            final String key,
            final int limit,
            final Duration window
    ) {
        if (key == null || key.isBlank() || limit < 1 || window == null
        ) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
        }
    }

    private static long toWindowMillis(final Duration window) {
        try {
            final long millis = window.toMillis();

            if (millis < 1 || millis >= Long.MAX_VALUE - System.currentTimeMillis()) {
                throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
            }
            return millis;
        } catch (ArithmeticException e) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage(), e);
        }
    }
}
