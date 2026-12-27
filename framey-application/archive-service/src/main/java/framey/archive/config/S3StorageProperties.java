package framey.archive.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

@ConfigurationProperties(prefix = "framey.archive.s3")
public record S3StorageProperties(
        String bucket,
        String region,
        @DefaultValue("10m") Duration uploadUrlTtl,
        @DefaultValue("1h") Duration viewUrlTtl,
        @DefaultValue("1s") Duration connectTimeout,
        @DefaultValue("2s") Duration readTimeout,
        @DefaultValue("2s") Duration attemptTimeout,
        @DefaultValue("5s") Duration callTimeout
) {

    public S3StorageProperties {
        Assert.hasText(bucket, "framey.archive.s3.bucket must not be blank");
        Assert.hasText(region, "framey.archive.s3.region must not be blank");
        requirePositive(uploadUrlTtl, "framey.archive.s3.upload-url-ttl");
        requirePositive(viewUrlTtl, "framey.archive.s3.view-url-ttl");
        requirePositive(connectTimeout, "framey.archive.s3.connect-timeout");
        requirePositive(readTimeout, "framey.archive.s3.read-timeout");
        requirePositive(attemptTimeout, "framey.archive.s3.attempt-timeout");
        requirePositive(callTimeout, "framey.archive.s3.call-timeout");
        Assert.isTrue(attemptTimeout.compareTo(callTimeout) <= 0,
                "framey.archive.s3.attempt-timeout must not exceed call-timeout");
    }

    private static void requirePositive(final Duration value, final String property) {
        Assert.isTrue(value != null && value.isPositive(), property + " must be positive");
    }
}
