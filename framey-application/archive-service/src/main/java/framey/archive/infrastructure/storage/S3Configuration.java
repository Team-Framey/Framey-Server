package framey.archive.infrastructure.storage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/**
 * 자격 증명은 SDK 기본 순서(환경 변수, EC2 IAM Role 등)를 따른다. 키를 설정 파일에 두지 않는다.
 */
@Configuration(proxyBeanMethods = false)
public class S3Configuration {

    @Bean(destroyMethod = "close")
    public AwsCredentialsProvider archiveS3CredentialsProvider() {
        return DefaultCredentialsProvider.builder().build();
    }

    @Bean(destroyMethod = "close")
    public S3Client archiveS3Client(
            final S3StorageProperties properties,
            final AwsCredentialsProvider archiveS3CredentialsProvider
    ) {
        return S3Client.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(archiveS3CredentialsProvider)
                .httpClientBuilder(UrlConnectionHttpClient.builder()
                        .connectionTimeout(properties.connectTimeout())
                        .socketTimeout(properties.readTimeout()))
                // 체크섬은 S3가 요구하는 요청(DeleteObjects 등)에만 계산한다
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .build();
    }

    @Bean(destroyMethod = "close")
    public S3Presigner archiveS3Presigner(
            final S3StorageProperties properties,
            final AwsCredentialsProvider archiveS3CredentialsProvider
    ) {
        return presigner(properties, archiveS3CredentialsProvider);
    }

    static S3Presigner presigner(final S3StorageProperties properties, final AwsCredentialsProvider credentials) {
        return S3Presigner.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(credentials)
                .build();
    }
}
