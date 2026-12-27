package framey.archive.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;

class S3ClientTimeoutTest {

    private static final String ENDPOINT_PROPERTY = "aws.endpointUrlS3";

    @Test
    @DisplayName("S3가 연결만 받고 응답하지 않으면 재시도까지 합쳐 전체 제한 시간 안에 실패한다")
    void failsWithinCallTimeout() throws Exception {
        final S3StorageProperties properties = new S3StorageProperties("framey-archive-test", "ap-northeast-2",
                Duration.ofMinutes(10), Duration.ofHours(1), Duration.ofSeconds(1), Duration.ofSeconds(2),
                Duration.ofMillis(400), Duration.ofSeconds(1));
        final var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("AKIDEXAMPLE", "fake"));

        try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            System.setProperty(ENDPOINT_PROPERTY, "http://127.0.0.1:" + silent.getLocalPort());
            try (var client = new S3Configuration().archiveS3Client(properties, credentials)) {
                final Instant start = Instant.now();

                assertThatThrownBy(() -> client.headObject(request ->
                        request.bucket("framey-archive-test").key("uploads/a")))
                        .isInstanceOf(SdkClientException.class);
                assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(1900));
            }
        } finally {
            System.clearProperty(ENDPOINT_PROPERTY);
        }
    }
}
