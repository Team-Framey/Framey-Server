package framey.member.domain.model.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MemberTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    @DisplayName("회원은 전달한 값을 그대로 담는다")
    void createsMemberFromValues() {
        final Member member = Member.create(
                1L,
                "nickname",
                "profile",
                true,
                NOW
        );

        assertThat(member.getMemberId()).isEqualTo(1L);
        assertThat(member.getNickname()).isEqualTo("nickname");
        assertThat(member.getProfileImageUrl()).isEqualTo("profile");
        assertThat(member.isOnboardingCompleted()).isTrue();
        assertThat(member.getLastLoginAt()).isEqualTo(NOW);
        assertThat(member.isDeleted()).isFalse();
    }

    @Test
    @DisplayName("온보딩 완료와 마지막 로그인 시각을 기록한다")
    void recordsOnboardingAndLogin() {
        final Member member = newMember();

        member.completeOnboarding();
        member.updateLastLoginAt(NOW);

        assertThat(member.isOnboardingCompleted()).isTrue();
        assertThat(member.getLastLoginAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("탈퇴하면 탈퇴 시각을 남기고 복구하면 지운다")
    void withdrawsAndRestores() {
        final Member member = newMember();

        member.withdraw(NOW);

        assertThat(member.getDeletedAt()).isEqualTo(NOW);

        member.restore();

        assertThat(member.isDeleted()).isFalse();
    }

    private static Member newMember() {
        return Member.create(
                null,
                null,
                null,
                false,
                null
        );
    }
}
