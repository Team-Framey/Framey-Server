package framey.member.domain.model.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.member.domain.model.session.constant.SessionRevokeReason;

class MemberSessionTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    @DisplayName("세션은 전달한 값을 담고 토큰 해시는 복사해 비교한다")
    void createsSession() {
        final UUID sessionId = UUID.randomUUID();
        final byte[] hash = {1, 2};
        final MemberSession session = MemberSession.of(
                sessionId, 1L, hash, NOW, NOW.plusSeconds(60), NOW, SessionRevokeReason.LOGOUT);
        hash[0] = 9;

        assertThat(session.getSessionId()).isEqualTo(sessionId);
        assertThat(session.getMemberId()).isEqualTo(1L);
        assertThat(session.getLastUsedAt()).isEqualTo(NOW);
        assertThat(session.getExpiresAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(session.getRevokedAt()).isEqualTo(NOW);
        assertThat(session.getRevokeReason()).isEqualTo(SessionRevokeReason.LOGOUT);
        assertThat(session.matches(new byte[] {1, 2})).isTrue();
    }

    @Test
    @DisplayName("토큰을 교체하면 해시를 바꾸고 교체 시각부터 45일로 만료를 연장한다")
    void rotatesToken() {
        final MemberSession session = newSession();
        final Instant later = NOW.plusSeconds(60);

        session.rotate(new byte[] {2}, later);

        assertThat(session.matches(new byte[] {1})).isFalse();
        assertThat(session.matches(new byte[] {2})).isTrue();
        assertThat(session.getLastUsedAt()).isEqualTo(later);
        assertThat(session.getExpiresAt()).isEqualTo(later.plus(Duration.ofDays(45)));
    }

    @Test
    @DisplayName("세션을 폐기하면 시각과 사유를 남긴다")
    void revokesSession() {
        final MemberSession session = newSession();

        session.revoke(SessionRevokeReason.LOGOUT, NOW);

        assertThat(session.getRevokedAt()).isEqualTo(NOW);
        assertThat(session.getRevokeReason()).isEqualTo(SessionRevokeReason.LOGOUT);
    }

    private static MemberSession newSession() {
        return MemberSession.of(null, 1L, new byte[] {1}, NOW, NOW.plusSeconds(60), null, null);
    }
}
