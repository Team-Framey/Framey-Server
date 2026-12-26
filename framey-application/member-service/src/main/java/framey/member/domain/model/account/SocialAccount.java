package framey.member.domain.model.account;

import framey.jpa.BaseEntity;
import framey.member.domain.model.account.constant.SocialProvider;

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
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "social_members",
        uniqueConstraints = {
                @UniqueConstraint(
                    name = "uk_social_member_provider",
                    columnNames = {"provider", "provider_id"}
                ),
                @UniqueConstraint(
                    name = "uk_social_member_member",
                    columnNames = "member_id"
                ),
                @UniqueConstraint(
                    name = "uk_social_member_email",
                    columnNames = "email"
                )
        }
)
public class SocialAccount extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long socialMemberId;

    @Column(updatable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private SocialProvider provider;

    @Column(updatable = false)
    private String providerId;

    private String name;

    private String email;

    public static SocialAccount of(
            final Long socialMemberId,
            final Long memberId,
            final SocialProvider provider,
            final String providerId,
            final String name,
            final String email
    ) {
        return new SocialAccount(
                socialMemberId,
                memberId,
                provider,
                providerId,
                name,
                email
        );
    }
}
