package framey.archive.infrastructure.limiter;

import java.time.Duration;
import java.util.OptionalLong;

import framey.archive.application.port.out.UploadLimiter;
import framey.security.application.port.out.limiter.RateLimiter;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 남용을 막는 보조 장치이므로 Redis를 쓸 수 없을 때는 저장까지 막지 않고 통과시킨다.
 */
@Slf4j
@RequiredArgsConstructor
public class RedisUploadLimiter implements UploadLimiter {

    private static final String KEY_PREFIX = "archive:upload-limit:";

    private final RateLimiter rateLimiter;
    private final int perMinute;
    private final int perDay;

    @Override
    public void acquire(final Long memberId) {
        final OptionalLong retryAfterSeconds;
        try {
            final OptionalLong minute = rateLimiter.acquire(KEY_PREFIX + "minute:" + memberId, perMinute,
                    Duration.ofMinutes(1));
            retryAfterSeconds = minute.isPresent() ? minute
                    : rateLimiter.acquire(KEY_PREFIX + "day:" + memberId, perDay, Duration.ofDays(1));
        } catch (BusinessException e) {
            log.error("[ARCHIVE_UPLOAD_LIMIT_SKIPPED] 발급 횟수를 확인하지 못해 제한 없이 발급합니다.", e);
            return;
        }
        if (retryAfterSeconds.isPresent()) {
            throw new TooManyRequestsException(CommonErrorCode.TOO_MANY_REQUESTS, retryAfterSeconds.getAsLong());
        }
    }
}
