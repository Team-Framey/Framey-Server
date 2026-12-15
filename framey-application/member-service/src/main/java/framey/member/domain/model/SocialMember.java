package framey.member.domain.model;

import framey.jpa.BaseEntity;
import framey.member.domain.constant.SocialProvider;
import framey.member.domain.exception.MemberErrorCode;
import framey.web.exception.InternalException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

import java.util.Locale;

@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(
        name = "social_members",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_social_member_provider",
                        columnNames = {"provider", "provider_id"}
                ),
                @UniqueConstraint(
                        name = "uk_social_member_member",
                        columnNames = {"member_id"}
                ),
                @UniqueConstraint(
                        name = "uk_social_member_email",
                        columnNames = {"email"}
                )
        }
)
public class SocialMember extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "social_member_id")
    private Long socialMemberId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private SocialProvider provider;

    @Column(name = "provider_id", nullable = false, updatable = false)
    private String providerId;

    @Column(length = 255, updatable = false)
    private String name;

    @Column(length = 255, updatable = false)
    private String email;

    public static SocialMember of(
            final Long memberId,
            final SocialProvider provider,
            final String providerId,
            final String name,
            final String verifiedEmail
    ) {
        if (providerId == null || providerId.isBlank()) {
            throw new InternalException(
                    MemberErrorCode.SOCIAL_PROVIDER_ID_REQUIRED
            );
        }

        return SocialMember.builder()
                .memberId(memberId)
                .provider(provider)
                .providerId(providerId)
                .name(normalizeNullable(name))
                .email(normalizeEmail(verifiedEmail))
                .build();
    }

    private static String normalizeEmail(final String email) {
        final String normalized = normalizeNullable(email);
        return normalized == null
                ? null
                : normalized.toLowerCase(Locale.ROOT);
    }

    private static String normalizeNullable(final String value) {
        return value == null || value.isBlank()
                ? null
                : value.strip();
    }
}
