package framey.member.domain.model.terms;

import framey.jpa.BaseEntity;
import framey.member.domain.model.terms.constant.AgreementDecision;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@AttributeOverride(
        name = "createdAt",
        column = @Column(name = "recorded_at", updatable = false)
)
@Table(name = "member_agreements")
public class MemberAgreement extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long agreementId;

    @Column(updatable = false)
    private Long memberId;

    @Column(updatable = false)
    private Long termsVersionId;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private AgreementDecision response;

    public static MemberAgreement of(
            final Long agreementId,
            final Long memberId,
            final Long termsVersionId,
            final AgreementDecision response
    ) {
        return new MemberAgreement(
                agreementId,
                memberId,
                termsVersionId,
                response
        );
    }
}
