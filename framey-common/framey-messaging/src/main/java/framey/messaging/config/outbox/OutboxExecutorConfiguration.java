package framey.messaging.config.outbox;

import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.infrastructure.logging.MdcTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

@Configuration(proxyBeanMethods = false)
public class OutboxExecutorConfiguration {

    @Bean(defaultCandidate = false)
    public ThreadPoolTaskExecutor outboxTaskExecutor(final MessagingProperties properties) {
        final MessagingProperties.Executor settings = properties.executor();

        final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

        executor.setCorePoolSize(
                settings.corePoolSize()
        );

        executor.setMaxPoolSize(
                settings.maxPoolSize()
        );

        executor.setQueueCapacity(
                settings.queueCapacity()
        );

        executor.setThreadNamePrefix("outbox-");

        executor.setTaskDecorator(new MdcTaskDecorator());

        executor.setRejectedExecutionHandler(
                new ThreadPoolExecutor.AbortPolicy()
        );

        executor.setWaitForTasksToCompleteOnShutdown(true);

        executor.setAwaitTerminationMillis(
                settings.awaitTermination().toMillis()
        );

        return executor;
    }
}
