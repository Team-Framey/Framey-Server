package framey.member.infrastructure.security;

import framey.member.application.dto.session.IssuedMemberToken;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReissueResponseSerializerTest {

    @Test
    @DisplayName("저장 형식으로 바꾼 재발급 응답을 그대로 복원한다")
    void restoresSerializedResponse() {
        final IssuedMemberToken token = new IssuedMemberToken("access", "refresh", Duration.ofMinutes(30));

        final String serialized = ReissueResponseSerializer.serialize(token);

        assertThat(serialized).isEqualTo("access\nrefresh\nPT30M");
        assertThat(ReissueResponseSerializer.deserialize(serialized)).isEqualTo(token);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "access\nrefresh",
            "access\nrefresh\nPT30M\nextra",
            "\nrefresh\nPT30M",
            "access\n\nPT30M",
            "access\nrefresh\nbroken",
            "access\nrefresh\nPT0S",
            "access\nrefresh\nPT-1S"
    })
    @DisplayName("값이 빠졌거나 유효 시간이 잘못된 재발급 응답은 거부한다")
    void rejectsInvalidResponse(final String response) {
        assertThatThrownBy(() -> ReissueResponseSerializer.deserialize(response))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("재발급 응답 형식이 올바르지 않습니다.");
    }
}
