package framey.archive.application.dto;

import java.time.Instant;
import java.util.List;

/**
 * urlExpiresAt은 항목들의 조회 주소 중 가장 먼저 만료되는 시각이다. 항목이 없으면 null이다.
 */
public record ArchivePageResult(
        List<ArchiveSummaryResult> items,
        String nextCursor,
        boolean hasNext,
        Instant urlExpiresAt
) {
}
