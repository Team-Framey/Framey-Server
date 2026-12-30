package framey.security.config;

import framey.security.domain.exception.AuthErrorCode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class SessionCheckConfigurationTest {

    private final SessionCheckConfiguration configuration = new SessionCheckConfiguration();

    @ParameterizedTest
    @CsvSource({
            "https://member.example.com, false, dev",
            "https://member.example.com, false, prod",
            "http://member-dev:8081, true, dev"
    })
    @DisplayName("HTTPS이거나 허용한 호스트의 HTTP이면 세션 확인 클라이언트를 만든다")
    void createsClient(final String baseUrl, final boolean allowInsecureHttp, final String profile) {
        assertThatCode(() -> create(baseUrl, allowInsecureHttp, profile))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
            "http://member-dev:8081, false, dev, SESSION_CHECK_HTTPS_REQUIRED",
            "http://other-host:8081, true, dev, SESSION_CHECK_HTTPS_REQUIRED",
            "ftp://member-dev, true, dev, SESSION_CHECK_HTTPS_REQUIRED",
            "http://member dev, true, dev, SESSION_CHECK_URL_INVALID",
            "https://member.example.com, true, prod, INSECURE_HTTP_NOT_ALLOWED"
    })
    @DisplayName("허용 조건을 벗어난 주소나 운영 환경의 평문 허용 설정은 거부한다")
    void rejectsClient(
            final String baseUrl,
            final boolean allowInsecureHttp,
            final String profile,
            final AuthErrorCode errorCode
    ) {
        assertThatThrownBy(() -> create(baseUrl, allowInsecureHttp, profile))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(errorCode.getMessage());
    }

    private void create(final String baseUrl, final boolean allowInsecureHttp, final String profile) {
        final AuthProperties.SessionCheck sessionCheck = new AuthProperties.SessionCheck(
                baseUrl,
                Duration.ofSeconds(1),
                Duration.ofSeconds(1),
                allowInsecureHttp,
                new ArrayList<>(List.of("member-dev"))
        );
        final AuthProperties properties = new AuthProperties(
                new AuthProperties.Jwt(null, "framey-member", "framey-api"),
                List.of(),
                sessionCheck,
                new AuthProperties.Internal("test-internal-secret")
        );
        final MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);

        configuration.httpMemberSessionValidator(properties, environment);
    }
}
