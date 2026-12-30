package framey.member.infrastructure.persistence.redis.session;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisVisitorSessionStoreTest {

    private static final String KEY = "auth:visitor:hash";
    private static final Duration TTL = Duration.ofMinutes(30);

    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisVisitorSessionStore store = new RedisVisitorSessionStore(
            redisTemplate, new RetryTemplate(RetryPolicy.builder().maxRetries(1).delay(Duration.ZERO).build()));

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(values);
    }

    @Test
    @DisplayName("일시적인 연결 실패는 재시도해서 결과를 돌려준다")
    void retriesTransientFailure() {
        final UUID visitorId = UUID.randomUUID();
        when(redisTemplate.execute(org.mockito.ArgumentMatchers.<RedisScript<String>>any(),
                eq(List.of(KEY)), eq(Long.toString(TTL.toMillis()))))
                .thenThrow(new RedisConnectionFailureException("down"))
                .thenReturn(visitorId.toString());

        assertThat(store.findAndExtend("hash", TTL)).contains(visitorId);
    }

    @Test
    @DisplayName("Redis 장애가 이어지면 세션 만료가 아닌 서비스 이용 불가로 응답한다")
    void reportsOutageAsUnavailable() {
        final RedisConnectionFailureException outage = new RedisConnectionFailureException("down");
        final UUID visitorId = UUID.randomUUID();
        when(values.get(KEY)).thenThrow(outage);
        when(redisTemplate.execute(org.mockito.ArgumentMatchers.<RedisScript<String>>any(),
                eq(List.of(KEY)), eq(Long.toString(TTL.toMillis())))).thenThrow(outage);
        doThrow(outage).when(values).set(KEY, visitorId.toString(), TTL);

        assertUnavailable(() -> store.checkSessionState("hash"));
        assertUnavailable(() -> store.findAndExtend("hash", TTL));
        assertUnavailable(() -> store.saveAsVisitorId("hash", visitorId, TTL));
    }

    @Test
    @DisplayName("저장된 식별자가 손상되었으면 만료로 처리하지 않고 서비스 이용 불가로 응답한다")
    void reportsCorruptedValueAsUnavailable() {
        when(values.get(KEY)).thenReturn("broken");

        assertUnavailable(() -> store.checkSessionState("hash"));
    }

    @Test
    @DisplayName("유효한 세션을 조회하면 활성 상태를 반환한다")
    void returnsActiveWhenSessionExists() {
        final UUID visitorId = UUID.randomUUID();
        when(values.get(KEY)).thenReturn(visitorId.toString());

        assertThat(store.checkSessionState("hash")).isTrue();
    }

    @Test
    @DisplayName("만료된 세션은 비활성 상태로 처리한다")
    void returnsInactiveWhenSessionExpired() {
        when(values.get(KEY)).thenReturn(null);

        assertThat(store.checkSessionState("hash")).isFalse();
    }

    @Test
    @DisplayName("만료된 세션을 인증하면 빈 결과를 반환한다")
    void returnsEmptyWhenSessionExpired() {
        when(redisTemplate.execute(org.mockito.ArgumentMatchers.<RedisScript<String>>any(),
                eq(List.of(KEY)), eq(Long.toString(TTL.toMillis())))).thenReturn(null);

        assertThat(store.findAndExtend("hash", TTL)).isEmpty();
    }

    @Test
    @DisplayName("표준 UUID 형식이 아닌 식별자는 서비스 이용 불가로 처리한다")
    void rejectsNonCanonicalVisitorId() {
        when(values.get(KEY)).thenReturn("1-1-1-1-1");

        assertUnavailable(() -> store.checkSessionState("hash"));
    }

    @Test
    @DisplayName("세션 인증 중 손상된 식별자가 조회되면 서비스 이용 불가로 처리한다")
    void rejectsCorruptedVisitorIdWhenAuthenticating() {
        when(redisTemplate.execute(org.mockito.ArgumentMatchers.<RedisScript<String>>any(),
                eq(List.of(KEY)), eq(Long.toString(TTL.toMillis())))).thenReturn("broken");

        assertUnavailable(() -> store.findAndExtend("hash", TTL));
    }

    private static void assertUnavailable(final ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }
}
