package framey.redis.config;

import java.time.Duration;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;

@AutoConfiguration
public class RedisRetryAutoConfiguration {

    private static final int MAX_RETRIES = 2;
    private static final Duration RETRY_DELAY = Duration.ofMillis(100);

    @Bean
    @ConditionalOnMissingBean(name = "redisRetryTemplate")
    public RetryTemplate redisRetryTemplate() {
        return new RetryTemplate(RetryPolicy.builder()
                .maxRetries(MAX_RETRIES)
                .delay(RETRY_DELAY)
                .includes(
                        RedisConnectionFailureException.class,
                        RedisSystemException.class,
                        QueryTimeoutException.class
                )
                .build());
    }
}
