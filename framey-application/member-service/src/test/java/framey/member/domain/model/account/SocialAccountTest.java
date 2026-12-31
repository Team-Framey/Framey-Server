package framey.member.domain.model.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.member.domain.model.account.constant.SocialProvider;

class SocialAccountTest {

    @Test
    @DisplayName("소셜 계정은 입력한 값을 그대로 담는다")
    void createsAccountFromValues() {
        final SocialAccount account = SocialAccount.of(
                2L,
                1L,
                SocialProvider.GOOGLE,
                "google-1",
                "name",
                "a@b.com"
        );

        assertThat(account.getSocialMemberId()).isEqualTo(2L);
        assertThat(account.getMemberId()).isEqualTo(1L);
        assertThat(account.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(account.getProviderId()).isEqualTo("google-1");
        assertThat(account.getName()).isEqualTo("name");
        assertThat(account.getEmail()).isEqualTo("a@b.com");
    }
}
