package framey.member.config.properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class JwtSigningPropertiesTest {

    private static final String PRIVATE_KEY = "framey.auth.signing.private-key";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    @DisplayName("설정한 개인키를 읽고 객체를 출력해도 값을 노출하지 않는다")
    void bindsWithoutExposingKey() {
        contextRunner.withPropertyValues(PRIVATE_KEY + "=raw-key").run(context -> {
            final JwtSigningProperties properties = context.getBean(JwtSigningProperties.class);

            assertThat(properties.getPrivateKey()).isEqualTo("raw-key");
            assertThat(properties.toString()).doesNotContain("raw-key");
        });
    }

    @Test
    @DisplayName("개인키가 없거나 비어 있으면 기동을 거부한다")
    void rejectsMissingKey() {
        contextRunner.run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage(PRIVATE_KEY + " is required"));
        contextRunner.withPropertyValues(PRIVATE_KEY + "=").run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage(PRIVATE_KEY + " is required"));
    }

    @EnableConfigurationProperties(JwtSigningProperties.class)
    static class TestConfiguration {
    }
}
