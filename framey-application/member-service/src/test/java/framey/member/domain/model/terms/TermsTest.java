package framey.member.domain.model.terms;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.member.domain.model.terms.constant.AgreementDecision;
import framey.member.domain.model.terms.constant.TermsActionType;

class TermsTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    @DisplayName("약관 종료 시각을 정해도 시작 시각은 유지한다")
    void endsTermsVersion() {
        final TermsVersion version = TermsVersion.of(
                3L,
                "SERVICE",
                "1",
                "title",
                TermsActionType.AGREE,
                true,
                "ref",
                NOW,
                null,
                1
        );

        version.endAt(NOW.plusSeconds(1));

        assertThat(version.getTermsVersionId()).isEqualTo(3L);
        assertThat(version.getTermsCode()).isEqualTo("SERVICE");
        assertThat(version.getEffectiveAt()).isEqualTo(NOW);
        assertThat(version.getEndsAt()).isEqualTo(NOW.plusSeconds(1));
    }

    @Test
    @DisplayName("약관 응답은 전달한 ID와 회원, 약관 버전, 응답 값을 담는다")
    void createsAgreement() {
        final MemberAgreement agreement = MemberAgreement.of(
                4L,
                1L,
                2L,
                AgreementDecision.AGREED
        );

        assertThat(agreement.getAgreementId()).isEqualTo(4L);
        assertThat(agreement.getMemberId()).isEqualTo(1L);
        assertThat(agreement.getTermsVersionId()).isEqualTo(2L);
        assertThat(agreement.getResponse()).isEqualTo(AgreementDecision.AGREED);
    }
}
