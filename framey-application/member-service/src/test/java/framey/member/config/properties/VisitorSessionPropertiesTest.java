package framey.member.config.properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class VisitorSessionPropertiesTest {

    private static final String PREFIX = "framey.auth.visitor.";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class)
            .withPropertyValues(
                    PREFIX + "idle-timeout=30m",
                    PREFIX + "issue-limit=20",
                    PREFIX + "issue-window=10m"
            );

    @Test
    @DisplayName("설정 파일의 만료 시간, 발급 횟수, 제한 구간을 읽는다")
    void bindsConfiguredValues() {
        contextRunner.run(context -> assertThat(context.getBean(VisitorSessionProperties.class))
                .isEqualTo(new VisitorSessionProperties(Duration.ofMinutes(30), 20, Duration.ofMinutes(10))));
    }

    @Test
    @DisplayName("최솟값인 1초와 1회는 허용한다")
    void acceptsMinimumValues() {
        contextRunner.withPropertyValues(
                PREFIX + "idle-timeout=1s",
                PREFIX + "issue-limit=1",
                PREFIX + "issue-window=1s"
        ).run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @CsvSource({
            "idle-timeout, 999ms, must be at least 1s",
            "issue-limit, 0, must be at least 1",
            "issue-window, 999ms, must be at least 1s"
    })
    @DisplayName("최솟값보다 작은 설정이 있으면 기동을 거부한다")
    void rejectsTooSmallValues(final String property, final String value, final String reason) {
        contextRunner.withPropertyValues(PREFIX + property + "=" + value)
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage(PREFIX + property + " " + reason));
    }

    @ParameterizedTest
    @CsvSource({
            "idle-timeout, is required",
            "issue-limit, must be at least 1",
            "issue-window, is required"
    })
    @DisplayName("필수 설정이 빠지면 기동을 거부한다")
    void rejectsMissingValues(final String missing, final String reason) {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(TestConfiguration.class);
        for (String property : new String[] {"idle-timeout=30m", "issue-limit=20", "issue-window=10m"}) {
            if (!property.startsWith(missing)) {
                runner = runner.withPropertyValues(PREFIX + property);
            }
        }

        runner.run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage(PREFIX + missing + " " + reason));
    }

    @EnableConfigurationProperties(VisitorSessionProperties.class)
    static class TestConfiguration {
    }
}
