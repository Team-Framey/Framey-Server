package framey.messaging.infrastructure.logging;

import org.slf4j.MDC;

import java.util.UUID;

public final class BackgroundTraceId implements AutoCloseable {

    private static final String TRACE_ID_KEY = "traceId";
    private static final int ID_LENGTH = 8;

    private final String previousTraceId;

    private BackgroundTraceId(final String prefix) {
        previousTraceId = MDC.get(TRACE_ID_KEY);
        final String suffix = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, ID_LENGTH);

        MDC.put(TRACE_ID_KEY, prefix + "-" + suffix);
    }

    public static BackgroundTraceId open(final String prefix) {
        return new BackgroundTraceId(prefix);
    }

    @Override
    public void close() {
        if (previousTraceId == null) {
            MDC.remove(TRACE_ID_KEY);
        } else {
            MDC.put(TRACE_ID_KEY, previousTraceId);
        }
    }
}
