package framey.member.domain.member;

import framey.member.domain.constant.Provider;
import framey.member.domain.model.Member;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MemberTest {

    private Member newMember() {
        return Member.of("test-1", Provider.GOOGLE, "framey@test.com");
    }

    @Test
    @DisplayName("가입 직후 회원은 온보딩이 완료되지 않았고 삭제되지 않은 상태다")
    void signUpInitialState() {
        Member member = newMember();

        assertThat(member.getProviderId()).isEqualTo("test-1");
        assertThat(member.getProvider()).isEqualTo(Provider.GOOGLE);
        assertThat(member.getEmail()).isEqualTo("framey@test.com");
        assertThat(member.isOnboardingCompleted()).isFalse();
        assertThat(member.needsOnboarding()).isTrue();
        assertThat(member.isDeleted()).isFalse();
        assertThat(member.getLastLoginAt()).isNull();
        assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    @DisplayName("온보딩을 완료 처리할 수 있다")
    void completeOnboarding() {
        Member member = newMember();
        member.completeOnboarding();

        assertThat(member.isOnboardingCompleted()).isTrue();
        assertThat(member.needsOnboarding()).isFalse();
    }

    @Test
    @DisplayName("최근 로그인 시각을 갱신할 수 있다")
    void updateLastLoginAt() {
        Member member = newMember();
        member.updateLastLoginAt();

        assertThat(member.getLastLoginAt()).isNotNull();
    }
}
