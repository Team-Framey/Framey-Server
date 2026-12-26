package framey.archive.application.dto;

import java.time.Instant;

import framey.archive.domain.model.CollageArchive;

public record ArchiveDetailResult(
        Long archiveId,
        String themeName,
        Instant savedAt,
        String imageUrl,
        Instant urlExpiresAt
) {

    public static ArchiveDetailResult from(final CollageArchive archive, final PresignedUrl imageUrl) {
        return new ArchiveDetailResult(archive.getArchiveId(), archive.getThemeName(), archive.getSavedAt(),
                imageUrl.url(), imageUrl.expiresAt());
    }
}
