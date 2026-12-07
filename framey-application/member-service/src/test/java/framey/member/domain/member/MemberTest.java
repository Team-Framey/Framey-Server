package framey.member.domain.member;

import framey.member.domain.constant.Provider;
import framey.member.domain.model.Member;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MemberTest {

    private Member newMember() {
        return Member.of("test-1", Provider.GOOGLE, "framey@test.com");
    }

    @Test
    @DisplayName("가입 직후 회원은 온보딩이 완료되지 않았고 삭제되지 않은 상태다")
    void signUpInitialState() {
        Member member = newMember();

        Assertions.assertThat(member.getProviderId()).isEqualTo("test-1");
        Assertions.assertThat(member.getProvider()).isEqualTo(Provider.GOOGLE);
        Assertions.assertThat(member.getEmail()).isEqualTo("framey@test.com");
        Assertions.assertThat(member.isOnboardingCompleted()).isFalse();
        Assertions.assertThat(member.needsOnboarding()).isTrue();
        Assertions.assertThat(member.isDeleted()).isFalse();
        Assertions.assertThat(member.getLastLoginAt()).isNull();
        Assertions.assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    @DisplayName("온보딩을 완료 처리할 수 있다")
    void completeOnboarding() {
        Member member = newMember();

        member.completeOnboarding();

        Assertions.assertThat(member.isOnboardingCompleted()).isTrue();
        Assertions.assertThat(member.needsOnboarding()).isFalse();
    }

    @Test
    @DisplayName("최근 로그인 시각을 갱신할 수 있다")
    void updateLastLoginAt() {
        Member member = newMember();

        member.updateLastLoginAt();

        Assertions.assertThat(member.getLastLoginAt()).isNotNull();
    }
}
