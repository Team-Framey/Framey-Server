package framey.archive.application.dto;

import java.time.Instant;

public record SaveArchiveResult(Long archiveId, Instant savedAt, SaveOutcome outcome) {

    public static SaveArchiveResult from(final RecordResult result) {
        return new SaveArchiveResult(result.archiveId(), result.savedAt(), result.outcome());
    }
}
