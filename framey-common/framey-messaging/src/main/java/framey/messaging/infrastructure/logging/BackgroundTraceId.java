package framey.messaging.infrastructure.logging;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.slf4j.MDC;

import java.util.UUID;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BackgroundTraceId {

    private static final String TRACE_ID_KEY = "traceId";
    private static final int ID_LENGTH = 8;

    public static MDC.MDCCloseable open(final String prefix) {
        final String suffix = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, ID_LENGTH);

        return MDC.putCloseable(TRACE_ID_KEY, prefix + "-" + suffix);
    }
}
