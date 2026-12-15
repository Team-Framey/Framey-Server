package framey.member.domain.model;

import framey.jpa.DeletableBaseAuditEntity;
import framey.member.domain.exception.MemberErrorCode;
import framey.web.exception.InternalException;
import framey.web.exception.InvalidStateException;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@AttributeOverride(
        name = "deletedAt",
        column = @Column(name = "withdrawn_at")
)
@Table(
        name = "members",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_member_nickname",
                        columnNames = {"nickname"}
                )
        }
)
public class Member extends DeletableBaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Column(nullable = false)
    private String nickname;

    private String profileImageUrl;

    @Column(nullable = false)
    private boolean onboardingCompleted;

    private Instant lastLoginAt;

    public static Member of(
            final String nickname,
            final String profileImageUrl
    ) {
        if (nickname == null || nickname.isBlank()) {
            throw new InternalException(
                    MemberErrorCode.NICKNAME_REQUIRED
            );
        }
        return Member.builder()
                .nickname(nickname.strip())
                .profileImageUrl(
                        profileImageUrl == null || profileImageUrl.isBlank() ? null : profileImageUrl
                )
                .onboardingCompleted(true)
                .build();
    }

    public void updateLastLoginAt(final Instant now) {
        this.lastLoginAt = now;
    }

    public void withdraw(final Instant now) {
        if (isWithdrawn()) {
            throw new InvalidStateException(
                    MemberErrorCode.MEMBER_ALREADY_WITHDRAWN
            );
        }
        markDeleted(now);
    }

    public void restore() {
        if (!isWithdrawn()) {
            throw new InvalidStateException(
                    MemberErrorCode.MEMBER_NOT_WITHDRAWN
            );
        }
        clearDeletedAt();
    }

    public boolean isWithdrawn() {
        return isDeleted();
    }

    public boolean isActive() {
        return !isWithdrawn();
    }

    public Instant getWithdrawnAt() {
        return getDeletedAt();
    }
}
