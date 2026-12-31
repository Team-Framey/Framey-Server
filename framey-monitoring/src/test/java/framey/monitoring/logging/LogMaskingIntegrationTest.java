package framey.monitoring.logging;

import lombok.extern.slf4j.Slf4j;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Slf4j
@ExtendWith(OutputCaptureExtension.class)
class LogMaskingIntegrationTest {

    @Test
    @DisplayName("공통 로그 설정은 콘솔과 파일에서 메시지와 예외의 민감 정보를 가린다")
    void masksConsoleAndFile(final CapturedOutput output) throws Exception {
        final String appName = "masking-test-" + UUID.randomUUID();

        final Path logFile = Path.of("logs/" + appName + ".log");

        try (var ignored = new SpringApplicationBuilder(TestApplication.class)
                .web(WebApplicationType.NONE)
                .properties("spring.application.name=" + appName, "spring.profiles.active=test")
                .run()
        ) {
            final String visitorToken = "visitor_" + "a".repeat(43);

            final String refreshToken = "550e8400-e29b-41d4-a716-446655440000." + "0".repeat(43);

            final IllegalStateException failure = new IllegalStateException("password=raw-password",
                    new IllegalArgumentException("secret=nested-secret"));
            failure.addSuppressed(new IllegalStateException("apiKey=suppressed-secret"));
            try (var context = MDC.putCloseable("traceId", visitorToken)) {
                log.error("설정 확인: {}", new KeyProperties("raw-private-key", 30), failure);
                log.info("토큰 확인: {} {}", visitorToken, refreshToken);
                log.info("Cookie: a=cookie-one; b=cookie-two; c=cookie-three");
                log.info("Set-Cookie: session=cookie-session; Path=/; HttpOnly");
                log.info("인증 Basic dTpw 완료");
                org.slf4j.LoggerFactory.getLogger("org.hibernate.SQL")
                        .debug("select * from example where password='sql-secret'");
            }
        }

        assertMasked(output.getOut());
        try {
            assertMasked(Files.readString(logFile));
        } finally {
            Files.deleteIfExists(logFile);
        }
    }

    private static void assertMasked(final String text) {
        assertThat(text)
                .contains("KeyProperties[privateKey=***, ttl=30]", "IllegalStateException: password=***")
                .contains(
                        "IllegalArgumentException: secret=***",
                        "apiKey=***",
                        "토큰 확인: *** ***",
                        "[***]",
                        "Cookie: ***",
                        "Set-Cookie: ***",
                        "인증 Basic *** 완료",
                        "select * from example where password=***"
                )
                .doesNotContain(
                        "raw-private-key",
                        "raw-password",
                        "nested-secret",
                        "suppressed-secret",
                        "cookie-one",
                        "cookie-two",
                        "cookie-three",
                        "cookie-session",
                        "dTpw",
                        "sql-secret",
                        "visitor_" + "a".repeat(43),
                        "550e8400-e29b-41d4-a716-446655440000." + "0".repeat(43)
                );
    }

    private record KeyProperties(String privateKey, int ttl) {
    }

    @Configuration
    static class TestApplication {
    }
}
