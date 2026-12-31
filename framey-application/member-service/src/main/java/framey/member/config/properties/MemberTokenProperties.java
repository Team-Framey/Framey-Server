package framey.member.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

import java.time.Duration;

@ConfigurationProperties(prefix = "framey.auth.member")
public record MemberTokenProperties(
        Duration accessTokenTtl,
        Duration reissueRetryWindow
) {

    private static final Duration MIN_DURATION = Duration.ofSeconds(1);

    public MemberTokenProperties {
        validateDuration(accessTokenTtl, "access-token-ttl");
        validateDuration(reissueRetryWindow, "reissue-retry-window");
    }

    private static void validateDuration(final Duration duration, final String property) {
        Assert.isTrue(duration != null && duration.compareTo(MIN_DURATION) >= 0,
                "framey.auth.member.%s must be at least 1s".formatted(property));
    }
}
