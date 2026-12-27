package framey.archive.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.config.S3Configuration;
import framey.archive.config.S3StorageProperties;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class S3ArchiveImageStorageTest {

    private static final String BUCKET = "framey-archive-test";

    private final S3StorageProperties properties = new S3StorageProperties(BUCKET, "ap-northeast-2",
            Duration.ofMinutes(10), Duration.ofHours(1), Duration.ofSeconds(1), Duration.ofSeconds(2),
            Duration.ofSeconds(2), Duration.ofSeconds(5));
    private final S3Client client = mock(S3Client.class);
    private final S3Presigner presigner = new S3Configuration().archiveS3Presigner(properties,
            StaticCredentialsProvider.create(AwsBasicCredentials.create("AKIDEXAMPLE", "fake-secret-for-signing")));
    private final S3ArchiveImageStorage storage = new S3ArchiveImageStorage(client, presigner, properties);

    @AfterEach
    void tearDown() {
        presigner.close();
    }

    @Test
    @DisplayName("업로드 주소는 임시 경로에 10분 동안 유효하고 형식·크기·호스트만 서명한다")
    void createsUploadUrl() {
        final Instant before = Instant.now();

        final PresignedUrl url = storage.createUploadUrl("uploads/1/work/up/image", new ImageFile("image/png", 1234));

        final URI uri = URI.create(url.url());
        assertThat(uri.getHost()).startsWith(BUCKET + ".");
        assertThat(uri.getPath()).isEqualTo("/uploads/1/work/up/image");
        assertThat(uri.getQuery())
                .contains("X-Amz-Expires=600")
                .contains("X-Amz-SignedHeaders=content-length;content-type;host");
        assertThat(url.url().toLowerCase()).doesNotContain("checksum");
        assertThat(url.expiresAt()).isBetween(before.plusSeconds(599), Instant.now().plusSeconds(601));
    }

    @Test
    @DisplayName("조회 주소는 1시간 동안 유효하고 호스트만 서명한다")
    void createsViewUrl() {
        final Instant before = Instant.now();

        final PresignedUrl url = storage.createViewUrl("archives/1/work/up/thumbnail");

        final URI uri = URI.create(url.url());
        assertThat(uri.getPath()).isEqualTo("/archives/1/work/up/thumbnail");
        assertThat(uri.getQuery()).contains("X-Amz-Expires=3600").contains("X-Amz-SignedHeaders=host");
        assertThat(url.url().toLowerCase()).doesNotContain("checksum");
        assertThat(url.expiresAt()).isBetween(before.plusSeconds(3599), Instant.now().plusSeconds(3601));
    }

    @Test
    @DisplayName("파일이 있으면 형식과 크기를 돌려준다")
    void findsFile() {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().contentType("image/jpeg").contentLength(42L).build());

        assertThat(storage.find("uploads/1/work/up/image")).contains(new ImageFile("image/jpeg", 42));

        final ArgumentCaptor<HeadObjectRequest> request = ArgumentCaptor.forClass(HeadObjectRequest.class);
        verify(client).headObject(request.capture());
        assertThat(request.getValue().bucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().key()).isEqualTo("uploads/1/work/up/image");
    }

    @Test
    @DisplayName("파일이 없으면 빈 값을 돌려준다")
    void returnsEmptyWhenMissing() {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().statusCode(404).build());

        assertThat(storage.find("uploads/1/work/up/image")).isEmpty();
    }

    @Test
    @DisplayName("404 상태의 S3 오류도 없는 파일로 본다")
    void returnsEmptyWhenNotFoundStatus() {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).build());

        assertThat(storage.find("uploads/1/work/up/image")).isEmpty();
    }

    @Test
    @DisplayName("S3 연결에 실패하면 503 CM-007로 바꾼다")
    void translatesConnectionFailure() {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(SdkClientException.create("connect timed out"));

        assertThatThrownBy(() -> storage.find("uploads/1/work/up/image"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("S3가 5xx로 응답하면 503 CM-007로 바꾼다")
    void translatesServerError() {
        when(client.copyObject(any(CopyObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(503).build());

        assertThatThrownBy(() -> storage.copy("uploads/a", "archives/a"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("권한 오류(403)는 설정 문제이므로 바꾸지 않고 그대로 던진다")
    void propagatesForbidden() {
        final S3Exception forbidden = (S3Exception) S3Exception.builder().statusCode(403).build();
        when(client.headObject(any(HeadObjectRequest.class))).thenThrow(forbidden);

        assertThatThrownBy(() -> storage.find("uploads/1/work/up/image")).isSameAs(forbidden);
    }

    @Test
    @DisplayName("복사는 같은 버킷 안에서 원본 키를 대상 키로 복사한다")
    void copiesWithinBucket() {
        storage.copy("uploads/1/w/u/image", "archives/1/w/u/image");

        final ArgumentCaptor<CopyObjectRequest> request = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(client).copyObject(request.capture());
        assertThat(request.getValue().sourceBucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().sourceKey()).isEqualTo("uploads/1/w/u/image");
        assertThat(request.getValue().destinationBucket()).isEqualTo(BUCKET);
        assertThat(request.getValue().destinationKey()).isEqualTo("archives/1/w/u/image");
    }

    @Test
    @DisplayName("복사할 원본 파일이 없으면 UPLOADED_IMAGE_NOT_FOUND로 바꾼다")
    void translatesMissingCopySource() {
        when(client.copyObject(any(CopyObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().statusCode(404).build());

        assertThatThrownBy(() -> storage.copy("uploads/a", "archives/a"))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
    }

    @Test
    @DisplayName("버킷이 없는 404는 설정 문제이므로 바꾸지 않고 그대로 던진다")
    void propagatesMissingBucketOnCopy() {
        final S3Exception missingBucket = (S3Exception) NoSuchBucketException.builder().statusCode(404).build();
        when(client.copyObject(any(CopyObjectRequest.class))).thenThrow(missingBucket);

        assertThatThrownBy(() -> storage.copy("uploads/a", "archives/a")).isSameAs(missingBucket);
    }

    @Test
    @DisplayName("삭제할 키가 없으면 S3를 호출하지 않는다")
    void skipsEmptyDelete() {
        storage.delete(List.of());

        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("키가 1,000개를 넘으면 1,000개씩 나눠 삭제한다")
    void deletesInChunks() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());
        final List<String> keys = IntStream.range(0, 1001).mapToObj(i -> "archives/1/" + i).toList();

        storage.delete(keys);

        final ArgumentCaptor<DeleteObjectsRequest> request = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client, times(2)).deleteObjects(request.capture());
        assertThat(request.getAllValues().get(0).delete().objects()).hasSize(1000);
        assertThat(request.getAllValues().get(1).delete().objects())
                .extracting(ObjectIdentifier::key).containsExactly("archives/1/1000");
    }

    @Test
    @DisplayName("삭제 응답이 200이어도 개별 오류가 있으면 실패로 처리한다")
    void failsOnPartialDeleteErrors() {
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder()
                .errors(S3Error.builder().key("archives/1/a").code("InternalError").build())
                .build());

        assertThatThrownBy(() -> storage.delete(List.of("archives/1/a", "archives/1/b")))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
    }

    @Test
    @DisplayName("접두어 삭제는 다음 페이지가 없을 때까지 조회하고 지운다")
    void deletesByPrefixAcrossPages() {
        when(client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(S3Object.builder().key("archives/1/a").build())
                        .isTruncated(true).nextContinuationToken("next").build())
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(S3Object.builder().key("archives/1/b").build())
                        .isTruncated(false).build());
        when(client.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(DeleteObjectsResponse.builder().build());

        storage.deleteByPrefix("archives/1/");

        final ArgumentCaptor<ListObjectsV2Request> list = ArgumentCaptor.forClass(ListObjectsV2Request.class);
        verify(client, times(2)).listObjectsV2(list.capture());
        assertThat(list.getAllValues()).allSatisfy(request -> {
            assertThat(request.bucket()).isEqualTo(BUCKET);
            assertThat(request.prefix()).isEqualTo("archives/1/");
            assertThat(request.maxKeys()).isEqualTo(1000);
        });
        assertThat(list.getAllValues().get(0).continuationToken()).isNull();
        assertThat(list.getAllValues().get(1).continuationToken()).isEqualTo("next");

        final ArgumentCaptor<DeleteObjectsRequest> delete = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(client, times(2)).deleteObjects(delete.capture());
        assertThat(delete.getAllValues()).flatMap(request -> request.delete().objects())
                .extracting(ObjectIdentifier::key).containsExactly("archives/1/a", "archives/1/b");
    }

    @Test
    @DisplayName("접두어에 파일이 없으면 삭제를 호출하지 않는다")
    void skipsDeleteWhenPrefixEmpty() {
        when(client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().isTruncated(false).build());

        storage.deleteByPrefix("uploads/1/");

        verify(client, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"archives/1", "/", " "})
    @DisplayName("접두어가 비었거나 '/'로 끝나지 않으면 다른 회원 파일까지 지우지 않도록 거부한다")
    void rejectsUnsafePrefix(final String prefix) {
        assertThatThrownBy(() -> storage.deleteByPrefix(prefix)).isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(client);
    }
}
