package framey.archive.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import framey.archive.application.service.ArchiveImageCleaner;
import framey.archive.infrastructure.scheduler.ArchiveImageCleanupScheduler;

@EnableScheduling
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "framey.archive.image-cleanup", name = "enabled", matchIfMissing = true)
public class ImageCleanupConfiguration {

    @Bean
    public ArchiveImageCleanupScheduler archiveImageCleanupScheduler(final ArchiveImageCleaner cleaner,
            final ArchiveProperties properties) {
        return new ArchiveImageCleanupScheduler(cleaner, properties.imageCleanup().maxPerRun());
    }
}
