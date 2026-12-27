package framey.archive.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

@ConfigurationProperties(prefix = "framey.archive")
public record ArchiveProperties(@DefaultValue ImageCleanup imageCleanup) {

    public record ImageCleanup(@DefaultValue("500") int maxPerRun) {

        public ImageCleanup {
            Assert.isTrue(maxPerRun > 0, "framey.archive.image-cleanup.max-per-run must be positive");
        }
    }
}
