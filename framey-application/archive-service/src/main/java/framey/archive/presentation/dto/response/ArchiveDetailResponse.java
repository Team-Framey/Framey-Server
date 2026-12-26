package framey.archive.presentation.dto.response;

import java.time.Instant;

import framey.archive.application.dto.ArchiveDetailResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "보관함 상세 응답")
public record ArchiveDetailResponse(
        @Schema(description = "보관함 항목 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        Long archiveId,
        @Schema(description = "저장 당시 테마 이름", example = "Simple", requiredMode = Schema.RequiredMode.REQUIRED)
        String themeName,
        @Schema(description = "저장 시각", example = "2026-12-27T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant savedAt,
        @Schema(description = "원본 이미지 조회 주소. 재공유·재다운로드에도 쓴다",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String imageUrl,
        @Schema(description = "imageUrl 만료 시각", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant urlExpiresAt
) {

    public static ArchiveDetailResponse from(final ArchiveDetailResult result) {
        return new ArchiveDetailResponse(result.archiveId(), result.themeName(), result.savedAt(),
                result.imageUrl(), result.urlExpiresAt());
    }
}
