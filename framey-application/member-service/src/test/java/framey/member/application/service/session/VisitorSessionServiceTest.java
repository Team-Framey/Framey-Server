package framey.member.application.service.session;

import framey.member.application.dto.session.IssuedVisitorToken;
import framey.member.application.port.out.session.VisitorSessionStore;
import framey.member.config.properties.VisitorSessionProperties;
import framey.security.domain.model.AuthenticatedVisitor;
import framey.security.infrastructure.token.SecureSecretProvider;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VisitorSessionServiceTest {

    private static final String CLIENT_IP = "203.0.113.1";
    private static final Duration IDLE_TIMEOUT = Duration.ofMinutes(30);

    private static final VisitorSessionProperties PROPERTIES =
            new VisitorSessionProperties(IDLE_TIMEOUT, 20, Duration.ofMinutes(10));

    private final VisitorSessionStore store = mock(VisitorSessionStore.class);
    private final VisitorTokenIssueLimiter limiter = mock(VisitorTokenIssueLimiter.class);
    private final VisitorSessionService service =
            new VisitorSessionService(
                    store,
                    new SecureSecretProvider(),
                    limiter,
                    PROPERTIES
            );

    @Test
    @DisplayName("발급한 토큰은 원문이 아닌 해시로 30분 동안 저장한다")
    void storesOnlyHashedToken() {
        final IssuedVisitorToken token = service.publishVisitorToken(CLIENT_IP);

        final ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(store).saveAsVisitorId(hash.capture(), any(UUID.class), eq(IDLE_TIMEOUT));

        assertThat(token.value()).startsWith("visitor_");
        assertThat(token.idleTimeout()).isEqualTo(IDLE_TIMEOUT);
        assertThat(hash.getValue()).matches("[0-9a-f]{64}").doesNotContain(token.value());
    }

    @Test
    @DisplayName("발급 한도를 넘으면 세션을 저장하지 않는다")
    void rejectsBeforeSaving() {
        doThrow(new TooManyRequestsException(CommonErrorCode.TOO_MANY_REQUESTS, 42))
                .when(limiter).check(CLIENT_IP);

        assertThatThrownBy(() -> service.publishVisitorToken(CLIENT_IP)).isInstanceOf(TooManyRequestsException.class);
        verifyNoInteractions(store);
    }

    @Test
    @DisplayName("발급할 때마다 서로 다른 토큰을 만든다")
    void issuesDistinctTokens() {
        assertThat(service.publishVisitorToken(CLIENT_IP).value())
                .isNotEqualTo(service.publishVisitorToken(CLIENT_IP).value());
    }

    @Test
    @DisplayName("저장된 세션을 인증하면 비회원 식별자를 돌려주고 만료 시간을 30분으로 연장한다")
    void authenticatesAndExtends() {
        final UUID visitorId = UUID.randomUUID();
        when(store.findAndExtend(anyString(), eq(IDLE_TIMEOUT))).thenReturn(Optional.of(visitorId));

        assertThat(service.authenticateAfterTimeExtend("visitor_token")).contains(new AuthenticatedVisitor(visitorId));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "visitor_", "member-token"})
    @DisplayName("비회원 토큰 형식이 아니면 저장소를 조회하지 않고 거부한다")
    void rejectsOtherFormats(final String token) {
        assertThat(service.isActive(token)).isFalse();
        assertThat(service.authenticateAfterTimeExtend(token)).isEmpty();
        verifyNoInteractions(store);
    }
}
