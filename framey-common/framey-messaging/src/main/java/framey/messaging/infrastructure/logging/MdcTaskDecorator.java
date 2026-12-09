package framey.messaging.infrastructure.logging;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(final Runnable task) {
        final Map<String, String> callerContext = MDC.getCopyOfContextMap();

        return () -> {
            final Map<String, String> workerContext = MDC.getCopyOfContextMap();

            apply(callerContext);
            try {
                task.run();
            } finally {
                apply(workerContext);
            }
        };
    }

    private void apply(final Map<String, String> context) {
        if (context == null) {
            MDC.clear();
            return;
        }
        MDC.setContextMap(context);
    }
}
