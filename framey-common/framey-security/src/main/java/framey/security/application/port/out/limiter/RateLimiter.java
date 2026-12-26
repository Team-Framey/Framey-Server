package framey.security.application.port.out.limiter;

import java.time.Duration;
import java.util.OptionalLong;

public interface RateLimiter {

    OptionalLong acquire(String key, int limit, Duration window);
}
