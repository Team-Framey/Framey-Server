package framey.member.domain.member;

import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.Member;
import framey.web.exception.InternalException;
import framey.web.exception.InvalidStateException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private Member newMember() {
        return Member.of("framey", "https://image.framey.com/1.png");
    }

    @Test
    @DisplayName("가입 직후 회원은 온보딩이 완료된 활성 상태다 (MVP1은 온보딩 로직 없음)")
    void signUpInitialState() {
        Member member = newMember();

        assertThat(member.getNickname()).isEqualTo("framey");
        assertThat(member.getProfileImageUrl()).isEqualTo("https://image.framey.com/1.png");
        assertThat(member.isOnboardingCompleted()).isTrue();
        assertThat(member.isActive()).isTrue();
        assertThat(member.isWithdrawn()).isFalse();
        assertThat(member.getLastLoginAt()).isNull();
        assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    @DisplayName("닉네임은 앞뒤 공백을 제거해 저장한다")
    void stripsNickname() {
        assertThat(Member.of("  framey  ", null).getNickname()).isEqualTo("framey");
    }

    @Test
    @DisplayName("닉네임이 비어 있으면 거부한다")
    void rejectsBlankNickname() {
        assertThatThrownBy(() -> Member.of(" ", null))
                .isInstanceOfSatisfying(InternalException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.NICKNAME_REQUIRED));
        assertThatThrownBy(() -> Member.of(null, null))
                .isInstanceOf(InternalException.class);
    }

    @Test
    @DisplayName("프로필 이미지가 비어 있으면 저장하지 않고, 길이 제한은 두지 않는다")
    void normalizesProfileImage() {
        assertThat(Member.of("framey", " ").getProfileImageUrl()).isNull();
        assertThat(Member.of("framey", "a".repeat(3000)).getProfileImageUrl()).hasSize(3000);
    }

    @Test
    @DisplayName("최근 로그인 시각은 인자로 받은 시각으로 갱신한다")
    void updateLastLoginAt() {
        final Member member = newMember();
        member.updateLastLoginAt(NOW);

        assertThat(member.getLastLoginAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("탈퇴하면 탈퇴 시각이 기록되고 비활성 상태가 된다")
    void withdraw() {
        final Member member = newMember();
        member.withdraw(NOW);

        assertThat(member.isWithdrawn()).isTrue();
        assertThat(member.isActive()).isFalse();
        assertThat(member.getWithdrawnAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("이미 탈퇴한 회원은 다시 탈퇴할 수 없다")
    void rejectsWithdrawTwice() {
        final Member member = newMember();
        member.withdraw(NOW);

        assertThatThrownBy(() -> member.withdraw(NOW.plusSeconds(1)))
                .isInstanceOfSatisfying(InvalidStateException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_ALREADY_WITHDRAWN));
        assertThat(member.getWithdrawnAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("탈퇴한 회원은 복구할 수 있다")
    void restore() {
        final Member member = newMember();
        member.withdraw(NOW);

        member.restore();

        assertThat(member.isActive()).isTrue();
        assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    @DisplayName("탈퇴 상태가 아닌 회원은 복구할 수 없다")
    void rejectsRestoreOfActiveMember() {
        assertThatThrownBy(() -> newMember().restore())
                .isInstanceOfSatisfying(InvalidStateException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_NOT_WITHDRAWN));
    }
}
