package framey.member.domain.model.session;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsedRefreshTokenTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID SESSION_ID = UUID.randomUUID();
    private static final UUID REQUEST_ID = UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(longs = {0, -10})
    @DisplayName("재시도 가능 시간이 0 이하이면 사용 이력을 만들지 않는다")
    void rejectsInvalidRetryWindow(final long seconds) {
        assertThatThrownBy(() -> create("encrypted", Duration.ofSeconds(seconds)))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("암호화된 응답이 없으면 새 사용 이력을 만들지 않는다")
    void rejectsMissingResponse(final String encryptedResponse) {
        assertThatThrownBy(() -> create(encryptedResponse, Duration.ofSeconds(10)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("응답이 정리된 이력은 복원할 수 있지만 재시도할 수 없다")
    void restoresClearedResponse() {
        final UsedRefreshToken token = UsedRefreshToken.restore(
                SESSION_ID,
                new byte[] {1},
                REQUEST_ID,
                NOW,
                new byte[] {2},
                null,
                NOW.plusSeconds(10)
        );

        assertThat(token.getEncryptedResponse()).isNull();
        assertThat(token.isRetryable(REQUEST_ID, NOW)).isFalse();
    }

    @Test
    @DisplayName("조회한 해시를 바꿔도 사용 이력의 값은 바뀌지 않는다")
    void protectsHashes() {
        final UsedRefreshToken token = create("encrypted", Duration.ofSeconds(10));

        token.getTokenHash()[0] = 9;
        token.getSuccessorHash()[0] = 9;

        assertThat(token.getTokenHash()).containsExactly(1);
        assertThat(token.getSuccessorHash()).containsExactly(2);
    }

    private static UsedRefreshToken create(final String encryptedResponse, final Duration retryWindow) {
        return UsedRefreshToken.create(
                SESSION_ID,
                new byte[] {1},
                REQUEST_ID,
                NOW,
                new byte[] {2},
                encryptedResponse,
                retryWindow
        );
    }
}
