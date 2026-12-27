package framey.archive.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class S3StoragePropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class);

    @Test
    @DisplayName("버킷과 리전만 지정하면 주소 만료와 제한 시간은 기본값을 쓴다")
    void appliesDefaults() {
        runner.withPropertyValues("framey.archive.s3.bucket=framey-archive", "framey.archive.s3.region=ap-northeast-2")
                .run(context -> {
                    final S3StorageProperties properties = context.getBean(S3StorageProperties.class);
                    assertThat(properties.uploadUrlTtl()).isEqualTo(Duration.ofMinutes(10));
                    assertThat(properties.viewUrlTtl()).isEqualTo(Duration.ofHours(1));
                    assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
                    assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(2));
                    assertThat(properties.attemptTimeout()).isEqualTo(Duration.ofSeconds(2));
                    assertThat(properties.callTimeout()).isEqualTo(Duration.ofSeconds(5));
                });
    }

    @Test
    @DisplayName("버킷이 비어 있으면 애플리케이션이 기동하지 않는다")
    void rejectsBlankBucket() {
        runner.withPropertyValues("framey.archive.s3.bucket= ", "framey.archive.s3.region=ap-northeast-2")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("버킷 설정이 없으면 애플리케이션이 기동하지 않는다")
    void rejectsMissingBucket() {
        runner.withPropertyValues("framey.archive.s3.region=ap-northeast-2")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("리전이 비어 있으면 애플리케이션이 기동하지 않는다")
    void rejectsBlankRegion() {
        runner.withPropertyValues("framey.archive.s3.bucket=framey-archive", "framey.archive.s3.region=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("한 번의 시도 제한이 전체 제한보다 길면 애플리케이션이 기동하지 않는다")
    void rejectsAttemptTimeoutLongerThanCallTimeout() {
        runner.withPropertyValues("framey.archive.s3.bucket=framey-archive", "framey.archive.s3.region=ap-northeast-2",
                        "framey.archive.s3.attempt-timeout=6s")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(S3StorageProperties.class)
    static class PropertiesConfiguration {
    }
}
