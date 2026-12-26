package framey.archive.application.dto;

import java.time.Instant;

public record UploadUrlResult(String uploadId, String imageUploadUrl, String thumbnailUploadUrl, Instant expiresAt) {

    public static UploadUrlResult of(final UploadId uploadId, final PresignedUrl image, final PresignedUrl thumbnail) {
        final Instant expiresAt = image.expiresAt().isBefore(thumbnail.expiresAt())
                ? image.expiresAt() : thumbnail.expiresAt();
        return new UploadUrlResult(uploadId.value(), image.url(), thumbnail.url(), expiresAt);
    }
}
