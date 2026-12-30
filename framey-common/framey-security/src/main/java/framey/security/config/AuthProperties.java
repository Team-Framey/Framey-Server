package framey.security.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "framey.auth")
public record AuthProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue List<String> publicPaths,
        @DefaultValue SessionCheck sessionCheck,
        @DefaultValue Internal internal
) {

    public record Internal(String secret) {
        public Internal {
            if (secret != null) {
                Assert.hasText(secret, "framey.auth.internal.secret must not be blank");
            }
        }
    }

    public record Jwt(
            String publicKey,
            @DefaultValue("framey-member") String issuer,
            @DefaultValue("framey-api") String audience
    ) {
        public Jwt {
            Assert.hasText(issuer, "framey.auth.jwt.issuer must not be blank");
            Assert.hasText(audience, "framey.auth.jwt.audience must not be blank");
        }
    }

    public record SessionCheck(
            String baseUrl,
            @DefaultValue("1s") Duration connectTimeout,
            @DefaultValue("2s") Duration readTimeout,
            @DefaultValue("false") boolean allowInsecureHttp,
            @DefaultValue List<String> allowedInsecureHosts
    ) {
        public SessionCheck {
            if (baseUrl != null) {
                Assert.hasText(baseUrl, "framey.auth.session-check.base-url must not be blank");
            }
            validateTimeout(connectTimeout, "framey.auth.session-check.connect-timeout");
            validateTimeout(readTimeout, "framey.auth.session-check.read-timeout");
        }

        private static void validateTimeout(final Duration timeout, final String property) {
            Assert.isTrue(timeout != null && timeout.compareTo(Duration.ofMillis(1)) >= 0,
                    property + " must be at least 1ms");
        }
    }
}
