package framey.member.application.service.session;

import framey.member.config.properties.VisitorSessionProperties;
import framey.security.application.port.out.limiter.RateLimiter;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VisitorTokenIssueLimiter {

    private static final String KEY_FORMAT = "rate-limit:%s:visitor-issue";

    private final RateLimiter rateLimiter;
    private final VisitorSessionProperties properties;

    public void check(final String clientIp) {
        final String key = KEY_FORMAT.formatted(clientIp);
        rateLimiter.acquire(key, properties.issueLimit(), properties.issueWindow())
                .ifPresent(retryAfter -> {
                    throw new TooManyRequestsException(CommonErrorCode.TOO_MANY_REQUESTS, retryAfter);
                });
    }
}
