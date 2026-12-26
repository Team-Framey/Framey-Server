package framey.member.domain.model.account;

import framey.jpa.DeletableBaseAuditEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@AttributeOverride(
        name = "deletedAt",
        column = @Column(name = "withdrawn_at")
)
@Table(
        name = "members",
        uniqueConstraints =
            @UniqueConstraint(
                    name = "uk_member_nickname",
                    columnNames = "nickname"
            )
)
public class Member extends DeletableBaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long memberId;

    private String nickname;

    private String profileImageUrl;

    private boolean onboardingCompleted;

    private Instant lastLoginAt;

    public static Member create(
            final Long memberId,
            final String nickname,
            final String profileImageUrl,
            final boolean onboardingCompleted,
            final Instant lastLoginAt
    ) {
        return new Member(
                memberId,
                nickname,
                profileImageUrl,
                onboardingCompleted,
                lastLoginAt
        );
    }

    public void completeOnboarding() {
        this.onboardingCompleted = true;
    }

    public void updateLastLoginAt(final Instant now) {
        this.lastLoginAt = now;
    }

    public void withdraw(final Instant now) {
        markDeleted(now);
    }

    public void restore() {
        clearDeletedAt();
    }
}
