package framey.member.domain.model.session;

import framey.member.domain.model.session.constant.SessionRevokeReason;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberSessionTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofDays(30));
    private static final Duration RETRY_WINDOW = Duration.ofSeconds(10);
    private static final UUID REQUEST_ID = UUID.randomUUID();
    private static final byte[] FIRST_HASH = {1};
    private static final byte[] SECOND_HASH = {2};

    @Test
    @DisplayName("세션을 만들면 30일 뒤 만료되고 토큰 해시는 복사해 비교한다")
    void createsSession() {
        final byte[] hash = {1, 2};

        final MemberSession session = MemberSession.create(1L, hash, NOW);
        hash[0] = 9;

        assertThat(session.getMemberId()).isEqualTo(1L);
        assertThat(session.getLastUsedAt()).isEqualTo(NOW);
        assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(session.getRevokedAt()).isNull();
        assertThat(session.getRevokeReason()).isNull();
        assertThat(session.matches(new byte[] {1, 2})).isTrue();
    }

    @Test
    @DisplayName("세션은 만료 시각 직전까지만 활성 상태다")
    void expiresAtBoundary() {
        final MemberSession session = newSession();

        assertThat(session.isActive(EXPIRES_AT.minusNanos(1))).isTrue();
        assertThat(session.isActive(EXPIRES_AT)).isFalse();
    }

    @Test
    @DisplayName("토큰을 교체하면 이전 토큰의 사용 이력을 돌려주고 만료를 교체 시각부터 30일로 연장한다")
    void rotatesToken() {
        final MemberSession session = newSession();
        final Instant later = NOW.plusSeconds(60);

        final UsedRefreshToken usedToken = rotate(session, later);

        assertThat(session.matches(FIRST_HASH)).isFalse();
        assertThat(session.matches(SECOND_HASH)).isTrue();
        assertThat(session.getLastUsedAt()).isEqualTo(later);
        assertThat(session.getExpiresAt()).isEqualTo(later.plus(Duration.ofDays(30)));
        assertThat(usedToken.getSessionId()).isEqualTo(session.getSessionId());
        assertThat(usedToken.getTokenHash()).isEqualTo(FIRST_HASH);
        assertThat(usedToken.getSuccessorHash()).isEqualTo(SECOND_HASH);
        assertThat(usedToken.getRequestId()).isEqualTo(REQUEST_ID);
        assertThat(usedToken.getUsedAt()).isEqualTo(later);
        assertThat(usedToken.getRetryUntil()).isEqualTo(later.plus(RETRY_WINDOW));
    }

    @Test
    @DisplayName("만료된 세션의 토큰은 교체하지 않고 상태를 유지한다")
    void rejectsExpiredSessionRotation() {
        final MemberSession session = newSession();

        assertThatThrownBy(() -> rotate(session, EXPIRES_AT)).isInstanceOf(IllegalStateException.class);

        assertThat(session.matches(FIRST_HASH)).isTrue();
        assertThat(session.getExpiresAt()).isEqualTo(EXPIRES_AT);
    }

    @Test
    @DisplayName("폐기된 세션의 토큰은 교체하지 않는다")
    void rejectsRevokedSessionRotation() {
        final MemberSession session = newSession();
        session.logout(NOW);

        assertThatThrownBy(() -> rotate(session, NOW)).isInstanceOf(IllegalStateException.class);

        assertThat(session.matches(FIRST_HASH)).isTrue();
    }

    @Test
    @DisplayName("로그아웃하면 폐기 시각과 로그아웃 사유를 남긴다")
    void logsOut() {
        final MemberSession session = newSession();

        session.logout(NOW);

        assertThat(session.isActive(NOW)).isFalse();
        assertThat(session.getRevokedAt()).isEqualTo(NOW);
        assertThat(session.getRevokeReason()).isEqualTo(SessionRevokeReason.LOGOUT);
    }

    @Test
    @DisplayName("이미 폐기된 세션은 처음 폐기한 시각과 사유를 유지한다")
    void preservesRevokeReason() {
        final MemberSession session = newSession();
        session.revokeForTokenReuse(NOW);

        session.logout(NOW.plusSeconds(1));

        assertThat(session.getRevokedAt()).isEqualTo(NOW);
        assertThat(session.getRevokeReason()).isEqualTo(SessionRevokeReason.TOKEN_REUSED);
    }

    @Test
    @DisplayName("만료된 세션은 로그아웃해도 폐기 사유를 남기지 않는다")
    void ignoresLogoutOfExpiredSession() {
        final MemberSession session = newSession();

        session.logout(EXPIRES_AT);

        assertThat(session.getRevokedAt()).isNull();
        assertThat(session.getRevokeReason()).isNull();
    }

    @Test
    @DisplayName("같은 요청은 10초가 되기 직전까지만 재시도할 수 있다")
    void allowsRetryWithinWindow() {
        final MemberSession session = newSession();
        final UsedRefreshToken usedToken = rotate(session, NOW);

        assertThat(session.canRetry(usedToken, REQUEST_ID, NOW.plus(RETRY_WINDOW).minusNanos(1))).isTrue();
        assertThat(session.canRetry(usedToken, REQUEST_ID, NOW.plus(RETRY_WINDOW))).isFalse();
    }

    @Test
    @DisplayName("요청 ID가 다르면 10초 안이어도 재시도할 수 없다")
    void rejectsRetryWithDifferentRequest() {
        final MemberSession session = newSession();
        final UsedRefreshToken usedToken = rotate(session, NOW);

        assertThat(session.canRetry(usedToken, UUID.randomUUID(), NOW)).isFalse();
    }

    @Test
    @DisplayName("다른 세션의 사용 이력으로는 재시도할 수 없다")
    void rejectsDifferentSessionRetry() {
        final MemberSession session = newSession();
        final UsedRefreshToken otherToken = rotate(newSession(), NOW);
        rotate(session, NOW);

        assertThat(session.canRetry(otherToken, REQUEST_ID, NOW)).isFalse();
    }

    @Test
    @DisplayName("재발급한 토큰이 이미 교체됐거나 세션이 폐기되면 재시도할 수 없다")
    void rejectsRetryAfterStateChanged() {
        final MemberSession rotated = newSession();
        final UsedRefreshToken rotatedToken = rotate(rotated, NOW);
        rotated.rotate(
                new byte[] {3},
                UUID.randomUUID(),
                "encrypted",
                RETRY_WINDOW,
                NOW
        );
        final MemberSession revoked = newSession();
        final UsedRefreshToken revokedToken = rotate(revoked, NOW);
        revoked.logout(NOW);

        assertThat(rotated.canRetry(rotatedToken, REQUEST_ID, NOW)).isFalse();
        assertThat(revoked.canRetry(revokedToken, REQUEST_ID, NOW)).isFalse();
    }

    private static MemberSession newSession() {
        final MemberSession session = MemberSession.create(1L, FIRST_HASH, NOW);
        ReflectionTestUtils.setField(session, "sessionId", UUID.randomUUID());
        return session;
    }

    private static UsedRefreshToken rotate(final MemberSession session, final Instant now) {
        return session.rotate(
                SECOND_HASH,
                REQUEST_ID,
                "encrypted",
                RETRY_WINDOW,
                now
        );
    }
}
