package framey.archive.application.dto;

import java.time.Instant;

import framey.archive.domain.model.CollageArchive;

public record ArchiveSummaryResult(Long archiveId, String themeName, Instant savedAt, String thumbnailUrl) {

    public static ArchiveSummaryResult from(final CollageArchive archive, final PresignedUrl thumbnailUrl) {
        return new ArchiveSummaryResult(archive.getArchiveId(), archive.getThemeName(), archive.getSavedAt(),
                thumbnailUrl.url());
    }
}
