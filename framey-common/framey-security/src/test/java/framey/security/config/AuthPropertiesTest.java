package framey.security.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthPropertiesTest {

    private static final Duration MIN_TIMEOUT = Duration.ofMillis(1);

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsBlankIssuerAndAudience(final String value) {
        assertThatThrownBy(() -> new AuthProperties.Jwt(null, value, "framey-api"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("issuer");

        assertThatThrownBy(() -> new AuthProperties.Jwt(null, "framey-member", value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("audience");
    }

    @Test
    void allowsMissingBaseUrlAndMinimumTimeout() {
        assertThatCode(() -> new AuthProperties.SessionCheck(
                null,
                MIN_TIMEOUT,
                MIN_TIMEOUT,
                false,
                List.of()
        ))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void rejectsConfiguredBlankBaseUrl(final String baseUrl) {
        assertThatThrownBy(() -> new AuthProperties.SessionCheck(
                baseUrl,
                MIN_TIMEOUT,
                MIN_TIMEOUT,
                false,
                List.of()
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("base-url");
    }

    @ParameterizedTest
    @MethodSource("invalidTimeouts")
    void rejectsInvalidTimeouts(final Duration timeout) {
        assertThatThrownBy(() -> new AuthProperties.SessionCheck(
                null,
                timeout,
                MIN_TIMEOUT,
                false,
                List.of()
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("connect-timeout");

        assertThatThrownBy(() -> new AuthProperties.SessionCheck(
                null,
                MIN_TIMEOUT,
                timeout,
                false,
                List.of()
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("read-timeout");
    }

    private static Stream<Duration> invalidTimeouts() {
        return Stream.of(
                null,
                Duration.ZERO,
                Duration.ofMillis(-1),
                Duration.ofNanos(999_999)
        );
    }
}
