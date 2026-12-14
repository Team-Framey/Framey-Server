package framey.member.domain.member;

import framey.member.domain.constant.SocialProvider;
import framey.member.domain.exception.MemberErrorCode;
import framey.web.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocialProviderTest {

    @Test
    @DisplayName("대소문자와 앞뒤 공백을 무시하고 소셜 플랫폼을 찾는다")
    void parsesIgnoringCaseAndWhitespace() {
        assertThat(SocialProvider.fromString(" kakao ")).isEqualTo(SocialProvider.KAKAO);
        assertThat(SocialProvider.fromString("GOOGLE")).isEqualTo(SocialProvider.GOOGLE);
    }

    @Test
    @DisplayName("비어 있는 소셜 플랫폼은 거부한다")
    void rejectsBlank() {
        assertThatThrownBy(() -> SocialProvider.fromString(" "))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.SOCIAL_PLATFORM_REQUIRED));
        assertThatThrownBy(() -> SocialProvider.fromString(null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("지원하지 않는 소셜 플랫폼은 거부한다")
    void rejectsUnsupported() {
        assertThatThrownBy(() -> SocialProvider.fromString("naver"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.SOCIAL_PLATFORM_NOT_SUPPORTED));
    }
}
