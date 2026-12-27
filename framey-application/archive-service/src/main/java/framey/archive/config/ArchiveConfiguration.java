package framey.archive.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import framey.archive.application.port.out.UploadLimiter;
import framey.archive.application.service.ConcurrentSaveLimiter;
import framey.archive.infrastructure.limiter.RedisUploadLimiter;
import framey.security.infrastructure.limiter.RedisRateLimiter;

@Configuration(proxyBeanMethods = false)
public class ArchiveConfiguration {

    @Bean
    public ConcurrentSaveLimiter concurrentSaveLimiter(final ArchiveProperties properties) {
        return new ConcurrentSaveLimiter(properties.save().maxConcurrent());
    }

    @Bean
    public UploadLimiter uploadLimiter(final StringRedisTemplate redisTemplate, final ArchiveProperties properties) {
        final ArchiveProperties.UploadLimit limit = properties.uploadLimit();

        return new RedisUploadLimiter(new RedisRateLimiter(redisTemplate), limit.perMinute(), limit.perDay());
    }
}
