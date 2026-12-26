package framey.archive.application.dto;

import java.time.Instant;
import java.util.UUID;

public record RecordArchiveCommand(
        Long memberId,
        UUID workId,
        Instant savedAt,
        Long themeId,
        String themeName,
        ArchiveImageKeys keys
) {
}
