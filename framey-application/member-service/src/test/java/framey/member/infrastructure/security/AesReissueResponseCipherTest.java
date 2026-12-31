package framey.member.infrastructure.security;

import framey.member.application.dto.session.IssuedMemberToken;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesReissueResponseCipherTest {

    private static final String SECRET = "a".repeat(43);
    private static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(30);

    private final AesReissueResponseCipher cipher = new AesReissueResponseCipher();

    @Test
    @DisplayName("암호화한 최초 토큰 발급 결과를 그대로 복원한다")
    void restoresIssuedToken() {
        final IssuedMemberToken token = createToken();
        final UUID requestId = UUID.randomUUID();

        final String encrypted = cipher.encrypt(token, SECRET, requestId);

        assertThat(cipher.decrypt(encrypted, SECRET, requestId)).isEqualTo(token);
    }

    @Test
    @DisplayName("최초 발급 당시의 Access Token 유효 시간을 복원한다")
    void restoresOriginalAccessTokenTtl() {
        final IssuedMemberToken token = new IssuedMemberToken(
                "access-token",
                "refresh-token",
                Duration.ofMinutes(15)
        );
        final UUID requestId = UUID.randomUUID();

        final String encrypted = cipher.encrypt(token, SECRET, requestId);

        assertThat(cipher.decrypt(encrypted, SECRET, requestId)).isEqualTo(token);
    }

    @Test
    @DisplayName("재발급 응답의 형식이 잘못되면 복원하지 않는다")
    void rejectsMalformedRestoredResponse() {
        final IssuedMemberToken token = new IssuedMemberToken(
                "access\ninvalid",
                "refresh-token",
                ACCESS_TOKEN_TTL
        );
        final UUID requestId = UUID.randomUUID();
        final String encrypted = cipher.encrypt(token, SECRET, requestId);

        assertThatThrownBy(() -> cipher.decrypt(encrypted, SECRET, requestId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("재발급 응답 형식이 올바르지 않습니다.");
    }

    @Test
    @DisplayName("최초 요청과 다른 요청 ID로 응답을 복원할 수 없다")
    void rejectsDifferentRequestId() {
        final String encrypted = cipher.encrypt(createToken(), SECRET, UUID.randomUUID());

        assertThatThrownBy(() -> cipher.decrypt(encrypted, SECRET, UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("최초 요청과 다른 Refresh Token 난수로 응답을 복원할 수 없다")
    void rejectsDifferentSecret() {
        final UUID requestId = UUID.randomUUID();
        final String encrypted = cipher.encrypt(createToken(), SECRET, requestId);

        assertThatThrownBy(() -> cipher.decrypt(encrypted, "b".repeat(43), requestId))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("잘못된 형식의 암호문은 복원하지 않는다")
    void rejectsInvalidEncryptedResponse() {
        assertThatThrownBy(() -> cipher.decrypt("invalid!", SECRET, UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    private IssuedMemberToken createToken() {
        return new IssuedMemberToken("access-token", "refresh-token", ACCESS_TOKEN_TTL);
    }
}
