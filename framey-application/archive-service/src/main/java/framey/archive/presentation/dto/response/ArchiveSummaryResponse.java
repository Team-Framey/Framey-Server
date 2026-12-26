package framey.archive.presentation.dto.response;

import java.time.Instant;

import framey.archive.application.dto.ArchiveSummaryResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "보관함 목록 항목")
public record ArchiveSummaryResponse(
        @Schema(description = "보관함 항목 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        Long archiveId,
        @Schema(description = "저장 당시 테마 이름", example = "Simple", requiredMode = Schema.RequiredMode.REQUIRED)
        String themeName,
        @Schema(description = "저장 시각", example = "2026-12-27T00:00:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant savedAt,
        @Schema(description = "썸네일 조회 주소(만료 시각은 urlExpiresAt)", requiredMode = Schema.RequiredMode.REQUIRED)
        String thumbnailUrl
) {

    public static ArchiveSummaryResponse from(final ArchiveSummaryResult result) {
        return new ArchiveSummaryResponse(result.archiveId(), result.themeName(), result.savedAt(),
                result.thumbnailUrl());
    }
}
