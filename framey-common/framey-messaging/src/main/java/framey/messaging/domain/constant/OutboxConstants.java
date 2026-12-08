package framey.messaging.domain.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Duration;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OutboxConstants {

    public static final int MAX_RETRY_COUNT = 20;
    public static final Duration BASE_RETRY_DELAY = Duration.ofSeconds(5);
    public static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);
    public static final int MAX_BACKOFF_EXPONENT = 6;
    public static final int MAX_ERROR_LENGTH = 500;
}
