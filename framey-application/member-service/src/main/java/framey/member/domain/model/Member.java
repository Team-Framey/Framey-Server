package framey.member.domain.model;

import framey.jpa.BaseEntity;
import framey.member.domain.constant.Provider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Email;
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
@Table(
        name = "members",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_member_provider",
                        columnNames = {"provider", "provider_id"}
                ),
                @UniqueConstraint(
                        name = "uk_member_email",
                        columnNames = {"email"}
                )
        }
)
public class Member extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private Provider provider;

    @Column(name = "provider_id", nullable = false)
    private String providerId;

    @Column(nullable = false, length = 100)
    private String name;

    private String nickname;

    private String profileImageUrl;

    @Email
    private String email;

    @Column(nullable = false)
    private boolean onboardingCompleted;

    @Column(nullable = false)
    private Boolean deleted;

    private Instant lastLoginAt;

    private Instant withdrawnAt;

    public static Member of(
            String providerId,
            Provider provider,
            String email
    ) {
        return Member.builder()
                .providerId(providerId)
                .provider(provider)
                .name("")
                .nickname("")
                .email(email)
                .onboardingCompleted(false)
                .deleted(false)
                .build();
    }

    public boolean needsOnboarding() {
        return !onboardingCompleted;
    }

    public void completeOnboarding() {
        this.onboardingCompleted = true;
    }

    public void updateProviderId(String providerId) {
        this.providerId = providerId;
    }

    public void updateLastLoginAt() {
        this.lastLoginAt = Instant.now();
    }

    public boolean isDeleted() {
        return Boolean.TRUE.equals(this.deleted);
    }

}
