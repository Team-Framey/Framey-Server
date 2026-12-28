package framey.member.domain.model.session;

import framey.jpa.BaseAuditEntity;
import framey.member.domain.model.session.constant.SessionRevokeReason;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(
        name = "member_sessions",
        uniqueConstraints = {
                @UniqueConstraint(
                    name = "uk_member_session_token_hash",
                    columnNames = {"refresh_token_hash"}
                )
        }
)
public class MemberSession extends BaseAuditEntity {

    private static final Duration INACTIVITY_TIMEOUT = Duration.ofDays(45);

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

    public static MemberSession of(
            final UUID sessionId,
            final Long memberId,
            final byte[] refreshTokenHash,
            final Instant lastUsedAt,
            final Instant expiresAt,
            final Instant revokedAt,
            final SessionRevokeReason revokeReason
    ) {
        return new MemberSession(
                sessionId,
                memberId,
                refreshTokenHash.clone(),
                lastUsedAt,
                expiresAt,
                revokedAt,
                revokeReason
        );
    }

    public boolean matches(final byte[] candidateHash) {
        return MessageDigest.isEqual(
                refreshTokenHash, candidateHash
        );
    }

    public void rotate(final byte[] newRefreshTokenHash, final Instant now) {
        this.refreshTokenHash = newRefreshTokenHash.clone();
        this.lastUsedAt = now;
        this.expiresAt = now.plus(INACTIVITY_TIMEOUT);
    }

    public void revoke(final SessionRevokeReason reason, final Instant now) {
        this.revokeReason = reason;
        this.revokedAt = now;
    }
}
