package framey.archive.application.dto;

import java.time.Instant;

import framey.archive.domain.model.CollageArchive;

public record SaveArchiveResult(Long archiveId, Instant savedAt, SaveOutcome outcome) {

    public static SaveArchiveResult of(final CollageArchive archive, final SaveOutcome outcome) {
        return new SaveArchiveResult(archive.getArchiveId(), archive.getSavedAt(), outcome);
    }
}
