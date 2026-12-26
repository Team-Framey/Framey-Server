package framey.archive.application.dto;

import java.time.Instant;

/**
 * replacedKeys는 REPLACED일 때 교체 전 파일 키이고, 그 밖에는 null이다.
 */
public record RecordResult(SaveOutcome outcome, Long archiveId, Instant savedAt, ArchiveImageKeys replacedKeys) {
}
