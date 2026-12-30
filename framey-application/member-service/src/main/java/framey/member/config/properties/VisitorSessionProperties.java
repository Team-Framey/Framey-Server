package framey.member.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

import java.time.Duration;

@ConfigurationProperties(prefix = "framey.auth.visitor")
public record VisitorSessionProperties(
        Duration idleTimeout,
        int issueLimit,
        Duration issueWindow
) {

    private static final Duration MIN_DURATION = Duration.ofSeconds(1);

    public VisitorSessionProperties {
        validateDuration(idleTimeout, "idle-timeout");
        validateDuration(issueWindow, "issue-window");

        Assert.isTrue(issueLimit >= 1,
                "framey.auth.visitor.issue-limit must be at least 1");
    }

    private static void validateDuration(final Duration duration, final String property) {
        Assert.notNull(duration,
                "framey.auth.visitor.%s is required".formatted(property));

        Assert.isTrue(duration.compareTo(MIN_DURATION) >= 0,
                "framey.auth.visitor.%s must be at least 1s".formatted(property));
    }
}
