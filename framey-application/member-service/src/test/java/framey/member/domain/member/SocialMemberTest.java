package framey.member.domain.member;

import framey.member.domain.constant.SocialProvider;
import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.SocialMember;
import framey.web.exception.InternalException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocialMemberTest {

    @Test
    @DisplayName("소셜 계정 정보를 정규화해 생성한다")
    void createsNormalizedSocialMember() {
        final SocialMember socialMember = SocialMember.of(
                1L, SocialProvider.GOOGLE, "provider-1", "  Framey  ", "  Framey@Test.COM "
        );

        assertThat(socialMember.getMemberId()).isEqualTo(1L);
        assertThat(socialMember.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(socialMember.getProviderId()).isEqualTo("provider-1");
        assertThat(socialMember.getName()).isEqualTo("Framey");
        assertThat(socialMember.getEmail()).isEqualTo("framey@test.com");
    }

    @Test
    @DisplayName("이름과 이메일이 비어 있으면 null로 저장한다")
    void blankNameAndEmailBecomeNull() {
        final SocialMember socialMember = SocialMember.of(
                1L, SocialProvider.KAKAO, "provider-1", " ", null
        );

        assertThat(socialMember.getName()).isNull();
        assertThat(socialMember.getEmail()).isNull();
    }

    @Test
    @DisplayName("소셜 사용자 식별자가 비어 있으면 InternalException으로 거부한다")
    void rejectsBlankProviderId() {
        assertThatThrownBy(() -> SocialMember.of(1L, SocialProvider.APPLE, " ", null, null))
                .isInstanceOfSatisfying(InternalException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.SOCIAL_PROVIDER_ID_REQUIRED));
    }
}
