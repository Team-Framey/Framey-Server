package framey.member.config.properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class MemberTokenPropertiesTest {

    private static final String PREFIX = "framey.auth.member.";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class)
            .withPropertyValues(PREFIX + "access-token-ttl=30m", PREFIX + "reissue-retry-window=1s");

    @Test
    @DisplayName("Access Token 만료 시간과 재시도 허용 시간을 읽고 최솟값 1초를 허용한다")
    void bindsConfiguredValues() {
        contextRunner.run(context -> assertThat(context.getBean(MemberTokenProperties.class))
                .isEqualTo(new MemberTokenProperties(Duration.ofMinutes(30), Duration.ofSeconds(1))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"access-token-ttl", "reissue-retry-window"})
    @DisplayName("1초보다 짧은 설정이 있으면 기동을 거부한다")
    void rejectsTooShortValues(final String property) {
        contextRunner.withPropertyValues(PREFIX + property + "=999ms")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage(PREFIX + property + " must be at least 1s"));
    }

    @EnableConfigurationProperties(MemberTokenProperties.class)
    static class TestConfiguration {
    }
}
