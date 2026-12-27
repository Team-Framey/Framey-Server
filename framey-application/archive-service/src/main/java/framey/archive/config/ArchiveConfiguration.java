package framey.archive.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import framey.archive.application.service.ConcurrentSaveLimiter;

@Configuration(proxyBeanMethods = false)
public class ArchiveConfiguration {

    @Bean
    public ConcurrentSaveLimiter concurrentSaveLimiter(final ArchiveProperties properties) {
        return new ConcurrentSaveLimiter(properties.save().maxConcurrent());
    }
}
