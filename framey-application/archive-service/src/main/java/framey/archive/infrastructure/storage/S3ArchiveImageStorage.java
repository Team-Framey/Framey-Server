package framey.archive.infrastructure.storage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.config.S3StorageProperties;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.awscore.presigner.PresignedRequest;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Error;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Slf4j
@Component
@RequiredArgsConstructor
public class S3ArchiveImageStorage implements ArchiveImageStorage {

    private static final int BATCH_SIZE = 1000;

    private final S3Client client;
    private final S3Presigner presigner;
    private final S3StorageProperties properties;

    @Override
    public PresignedUrl createUploadUrl(final String key, final ImageFile file) {
        return presign("createUploadUrl", key, () -> presigner.presignPutObject(request -> request
                .signatureDuration(properties.uploadUrlTtl())
                .putObjectRequest(PutObjectRequest.builder()
                        .bucket(properties.bucket())
                        .key(key)
                        .contentType(file.contentType())
                        .contentLength(file.contentLength())
                        .build())));
    }

    @Override
    public PresignedUrl createViewUrl(final String key) {
        return presign("createViewUrl", key, () -> presigner.presignGetObject(request -> request
                .signatureDuration(properties.viewUrlTtl())
                .getObjectRequest(GetObjectRequest.builder().bucket(properties.bucket()).key(key).build())));
    }

    @Override
    public Optional<ImageFile> find(final String key) {
        try {
            final HeadObjectResponse response = call("find", key, () -> client.headObject(HeadObjectRequest.builder()
                    .bucket(properties.bucket())
                    .key(key)
                    .build()));
            return Optional.of(new ImageFile(response.contentType(), response.contentLength()));
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    @Override
    public void copy(final String sourceKey, final String targetKey) {
        try {
            call("copy", sourceKey, () -> client.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(properties.bucket())
                    .sourceKey(sourceKey)
                    .destinationBucket(properties.bucket())
                    .destinationKey(targetKey)
                    .build()));
        } catch (NoSuchKeyException e) {
            throw new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND);
        }
    }

    @Override
    public void delete(final Collection<String> keys) {
        final List<String> remaining = List.copyOf(keys);
        for (int from = 0; from < remaining.size(); from += BATCH_SIZE) {
            deleteBatch(remaining.subList(from, Math.min(from + BATCH_SIZE, remaining.size())));
        }
    }

    @Override
    public void deleteByPrefix(final String prefix) {
        if (prefix == null || prefix.isBlank() || !prefix.endsWith("/") || prefix.startsWith("/")) {
            throw new IllegalArgumentException("삭제 접두어는 비어 있지 않고 '/'로 끝나야 합니다: " + prefix);
        }
        String continuationToken = null;
        do {
            final String token = continuationToken;
            final ListObjectsV2Response page = call("deleteByPrefix", prefix, () -> client.listObjectsV2(
                    ListObjectsV2Request.builder()
                            .bucket(properties.bucket())
                            .prefix(prefix)
                            .maxKeys(BATCH_SIZE)
                            .continuationToken(token)
                            .build()));
            deleteBatch(page.contents().stream().map(S3Object::key).toList());
            continuationToken = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
        } while (continuationToken != null);
    }

    private void deleteBatch(final List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        final List<ObjectIdentifier> objects = new ArrayList<>(keys.size());
        keys.forEach(key -> objects.add(ObjectIdentifier.builder().key(key).build()));
        final DeleteObjectsResponse response = call("delete", keys.getFirst(), () -> client.deleteObjects(
                DeleteObjectsRequest.builder()
                        .bucket(properties.bucket())
                        .delete(Delete.builder().objects(objects).quiet(true).build())
                        .build()));
        // S3는 일부 파일 삭제에 실패해도 200으로 응답하고 본문에 개별 오류를 담는다
        if (response.hasErrors() && !response.errors().isEmpty()) {
            final S3Error first = response.errors().getFirst();
            log.error("[ARCHIVE_S3_DELETE_PARTIAL_FAILURE] failed={} firstKey={} firstCode={}",
                    response.errors().size(), first.key(), first.code());
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    private PresignedUrl presign(final String operation, final String key,
            final Supplier<? extends PresignedRequest> action) {
        final PresignedRequest request = call(operation, key, action);
        return new PresignedUrl(request.url().toString(), request.expiration());
    }

    private <T> T call(final String operation, final String key, final Supplier<T> action) {
        try {
            return action.get();
        } catch (SdkClientException e) {
            log.error("[ARCHIVE_S3_UNAVAILABLE] operation={} key={}", operation, key, e);
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        } catch (S3Exception e) {
            if (e.statusCode() >= 500) {
                log.error("[ARCHIVE_S3_UNAVAILABLE] operation={} key={} status={}", operation, key, e.statusCode(), e);
                throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
            }
            throw e;
        }
    }
}
