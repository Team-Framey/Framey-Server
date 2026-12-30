package framey.member.domain.model.session.vo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefreshTokenTest {

    private static final UUID SESSION_ID = UUID.randomUUID();
    private static final String SECRET = "A".repeat(43);

    @Test
    @DisplayName("문자열로 바꾼 토큰은 다시 읽을 수 있다")
    void roundTrips() {
        final RefreshToken token = new RefreshToken(SESSION_ID, SECRET);

        assertThat(RefreshToken.parse(token.value())).contains(token);
    }

    @Test
    @DisplayName("형식이 잘못된 토큰 문자열은 읽지 않는다")
    void rejectsMalformedTokens() {
        assertThat(RefreshToken.parse(null)).isEmpty();
        assertThat(RefreshToken.parse("1-1-1-1-1." + SECRET)).isEmpty();
        assertThat(RefreshToken.parse(SESSION_ID + "." + SECRET + "=")).isEmpty();
        assertThat(RefreshToken.parse(SESSION_ID + "." + "A".repeat(42) + "+")).isEmpty();
        assertThat(RefreshToken.parse(SESSION_ID + "." + "A".repeat(42) + "B")).isEmpty();
    }

    @Test
    @DisplayName("세션 ID가 없거나 난수 형식이 잘못되면 직접 생성할 수 없다")
    void rejectsInvalidSecret() {
        assertThatThrownBy(() -> new RefreshToken(null, SECRET)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RefreshToken(SESSION_ID, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RefreshToken(SESSION_ID, "invalid")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RefreshToken(SESSION_ID, "A".repeat(42) + "+"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
