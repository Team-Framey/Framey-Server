package framey.archive.presentation.dto.response;

import java.time.Instant;
import java.util.List;

import framey.archive.application.dto.ArchivePageResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "보관함 목록 응답")
public record ArchivePageResponse(
        @Schema(description = "최신 저장 순 항목", requiredMode = Schema.RequiredMode.REQUIRED)
        List<ArchiveSummaryResponse> items,
        @Schema(description = "다음 페이지 커서. 다음 페이지가 없으면 null", nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        String nextCursor,
        @Schema(description = "다음 페이지 존재 여부", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean hasNext,
        @Schema(description = "목록의 조회 주소 중 가장 먼저 만료되는 시각. 항목이 없으면 null", nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED)
        Instant urlExpiresAt
) {

    public static ArchivePageResponse from(final ArchivePageResult result) {
        return new ArchivePageResponse(
                result.items().stream().map(ArchiveSummaryResponse::from).toList(),
                result.nextCursor(),
                result.hasNext(),
                result.urlExpiresAt()
        );
    }
}
