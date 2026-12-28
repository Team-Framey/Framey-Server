package framey.member.application.dto.session;

import java.time.Duration;

public record IssuedVisitorToken(
        String value,
        Duration idleTimeout
) {
}
