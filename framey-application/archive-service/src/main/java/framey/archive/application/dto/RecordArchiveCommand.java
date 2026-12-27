package framey.archive.application.dto;

import java.util.UUID;

/**
 * temp는 앱이 올린 임시 파일, target은 이번에 복사한 최종 파일이다.
 */
public record RecordArchiveCommand(
        Long memberId,
        UUID workId,
        UploadId uploadId,
        Long themeId,
        String themeName,
        ArchiveImageKeys temp,
        ArchiveImageKeys target
) {
}
