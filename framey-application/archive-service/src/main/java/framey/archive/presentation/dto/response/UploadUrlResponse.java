package framey.archive.presentation.dto.response;

import java.time.Instant;

import framey.archive.application.dto.UploadUrlResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "업로드 주소 발급 응답")
public record UploadUrlResponse(
        @Schema(description = "저장 요청에 그대로 보낼 업로드 ID", requiredMode = Schema.RequiredMode.REQUIRED)
        String uploadId,
        @Schema(description = "최종 이미지 PUT 주소", requiredMode = Schema.RequiredMode.REQUIRED)
        String imageUploadUrl,
        @Schema(description = "썸네일 PUT 주소", requiredMode = Schema.RequiredMode.REQUIRED)
        String thumbnailUploadUrl,
        @Schema(description = "두 주소 중 먼저 만료되는 시각", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant expiresAt
) {

    public static UploadUrlResponse from(final UploadUrlResult result) {
        return new UploadUrlResponse(result.uploadId(), result.imageUploadUrl(), result.thumbnailUploadUrl(),
                result.expiresAt());
    }
}
