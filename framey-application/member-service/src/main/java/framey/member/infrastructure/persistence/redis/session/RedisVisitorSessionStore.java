package framey.member.infrastructure.persistence.redis.session;

import framey.member.application.port.out.session.VisitorSessionStore;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.retry.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Repository
public class RedisVisitorSessionStore implements VisitorSessionStore {

    private static final String KEY_PREFIX = "auth:visitor:";
    private static final DefaultRedisScript<String> FIND_AND_EXTEND = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if not value then
                return nil
            end
            local pattern = '^' .. string.rep('%x', 8) .. '%-' .. string.rep('%x', 4)
                .. '%-' .. string.rep('%x', 4) .. '%-' .. string.rep('%x', 4)
                .. '%-' .. string.rep('%x', 12) .. '$'
            if not string.match(value, pattern) then
                return value
            end
            return redis.call('GETEX', KEYS[1], 'PX', ARGV[1])
            """, String.class);

    private final StringRedisTemplate redisTemplate;
    private final RetryTemplate retryTemplate;

    public RedisVisitorSessionStore(
            final StringRedisTemplate redisTemplate,
            @Qualifier("redisRetryTemplate") final RetryTemplate retryTemplate
    ) {
        this.redisTemplate = redisTemplate;
        this.retryTemplate = retryTemplate;
    }

    // 토큰 해시를 키로 사용해 비회원 식별자와 만료 시간을 함께 저장
    @Override
    public void saveAsVisitorId(
            final String tokenHash,
            final UUID visitorId,
            final Duration timeToLive
    ) {
        final String key = sessionKey(tokenHash);

        executeWithRetry("SET", () -> {
            redisTemplate.opsForValue().set(key, visitorId.toString(), timeToLive);
            return null;
        });
    }

    // 만료 시간을 변경하지 않고 세션의 유효성을 확인
    @Override
    public boolean checkSessionState(final String tokenHash) {
        final String key = sessionKey(tokenHash);
        final String value = executeWithRetry("GET", () -> redisTemplate.opsForValue().get(key));

        return parseVisitorId(value).isPresent();
    }

    // GETEX를 사용해 세션 조회와 만료 시간 갱신을 원자적으로 처리
    @Override
    public Optional<UUID> findAndExtend(final String tokenHash, final Duration timeToLive) {
        final String key = sessionKey(tokenHash);
        final String value = executeWithRetry("EVAL",
                () -> redisTemplate.execute(FIND_AND_EXTEND, List.of(key), Long.toString(timeToLive.toMillis())));

        return parseVisitorId(value);
    }

    // 만료된 세션과 저장된 식별자가 손상된 경우를 구분
    private Optional<UUID> parseVisitorId(final String value) {
        if (value == null) {
            return Optional.empty();
        }

        try {
            final UUID visitorId = UUID.fromString(value);

            if (!visitorId.toString().equalsIgnoreCase(value)) {
                throw new IllegalArgumentException("Invalid visitor UUID format");
            }

            return Optional.of(visitorId);
        } catch (IllegalArgumentException e) {
            log.warn("저장된 비회원 식별자의 형식이 올바르지 않습니다.");
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    // 공통 Redis 재시도 정책을 적용하고 최종 실패 시 503으로 처리
    private <T> T executeWithRetry(
            final String operationName,
            final Retryable<T> operation
    ) {
        try {
            return retryTemplate.execute(operation);
        } catch (RetryException e) {
            log.warn("비회원 세션 저장소 요청에 실패했습니다. operation={}", operationName, e);

            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    private static String sessionKey(final String tokenHash) {
        return KEY_PREFIX + tokenHash;
    }
}
