package framey.member.domain.model.session;

import framey.jpa.BaseAuditEntity;
import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.session.constant.SessionRevokeReason;
import jakarta.persistence.*;
import lombok.*;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(
        name = "member_sessions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_member_session_token_hash",
                columnNames = "refresh_token_hash"
        )
)
public class MemberSession extends BaseAuditEntity {

    // 마지막 토큰 재발급 기준 로그인 유지 기간
    private static final Duration INACTIVITY_TIMEOUT = Duration.ofDays(30);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID sessionId;

    @Column(updatable = false)
    private Long memberId;

    @Getter(AccessLevel.NONE)
    private byte[] refreshTokenHash;

    private Instant lastUsedAt;

    private Instant expiresAt;

    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    private SessionRevokeReason revokeReason;

    private MemberSession(final Long memberId, final byte[] refreshTokenHash, final Instant now) {
        this.memberId = memberId;
        renew(refreshTokenHash, now);
    }

    public static MemberSession create(final Long memberId, final byte[] refreshTokenHash, final Instant now) {
        return new MemberSession(memberId, refreshTokenHash, now);
    }

    public boolean isActive(final Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }

    // 현재 Refresh Token 일치 여부
    public boolean matches(final byte[] candidateHash) {
        return MessageDigest.isEqual(refreshTokenHash, candidateHash);
    }

    // 최초 응답 재전달 가능 여부, 후속 토큰이 현재 토큰인 경우로 한정
    public boolean canRetry(final UsedRefreshToken usedToken, final UUID requestId, final Instant now) {
        return isActive(now)
                && usedToken.getSessionId().equals(sessionId)
                && usedToken.isRetryable(requestId, now)
                && matches(usedToken.getSuccessorHash());
    }

    // 새 토큰으로 교체와 이전 토큰의 사용 이력 생성
    public UsedRefreshToken rotate(
            final byte[] newRefreshTokenHash,
            final UUID requestId,
            final String encryptedResponse,
            final Duration retryWindow,
            final Instant now
    ) {
        validateActive(now);

        final UsedRefreshToken usedToken = UsedRefreshToken.create(
                sessionId,
                refreshTokenHash,
                requestId,
                now,
                newRefreshTokenHash,
                encryptedResponse,
                retryWindow
        );

        renew(newRefreshTokenHash, now);

        return usedToken;
    }

    public void logout(final Instant now) {
        revoke(SessionRevokeReason.LOGOUT, now);
    }

    public void revokeForTokenReuse(final Instant now) {
        revoke(SessionRevokeReason.TOKEN_REUSED, now);
    }

    private void validateActive(final Instant now) {
        if (!isActive(now)) {
            throw new IllegalStateException(MemberErrorCode.INACTIVE_SESSION_ROTATION_NOT_ALLOWED.getMessage());
        }
    }

    private void renew(final byte[] newRefreshTokenHash, final Instant now) {
        this.refreshTokenHash = newRefreshTokenHash.clone();
        this.lastUsedAt = now;
        this.expiresAt = now.plus(INACTIVITY_TIMEOUT);
    }

    // 최초 폐기 사유 보존
    private void revoke(final SessionRevokeReason reason, final Instant now) {
        if (!isActive(now)) {
            return;
        }

        this.revokeReason = reason;
        this.revokedAt = now;
    }
}
