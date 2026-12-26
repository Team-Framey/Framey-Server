package framey.archive.presentation.dto.response;

import java.time.Instant;

import framey.archive.application.dto.SaveArchiveResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "보관함 저장 응답. 이전 업로드라 반영하지 않았거나 이미 저장된 요청이면 현재 저장된 결과를 준다")
public record SaveArchiveResponse(
        @Schema(description = "보관함 항목 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        Long archiveId,
        @Schema(description = "저장 시각(업로드 주소 발급 시각)", example = "2026-12-27T00:00:00Z",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Instant savedAt
) {

    public static SaveArchiveResponse from(final SaveArchiveResult result) {
        return new SaveArchiveResponse(result.archiveId(), result.savedAt());
    }
}
