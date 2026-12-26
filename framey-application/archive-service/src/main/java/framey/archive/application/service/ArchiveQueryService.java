package framey.archive.application.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.application.dto.ArchiveDetailResult;
import framey.archive.application.dto.ArchivePageResult;
import framey.archive.application.dto.ArchiveSummaryResult;
import framey.archive.application.dto.GetArchivePageCommand;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;

@Service
@Validated
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArchiveQueryService {

    private final CollageArchiveRepository repository;
    private final ArchiveImageStorage storage;

    public ArchivePageResult getPage(@Valid final GetArchivePageCommand command) {
        final ArchiveCursor cursor = command.cursor() == null || command.cursor().isBlank()
                ? null : ArchiveCursor.decode(command.cursor());
        final List<CollageArchive> fetched = repository.findPage(command.memberId(), cursor, command.size() + 1);
        final boolean hasNext = fetched.size() > command.size();
        final List<CollageArchive> archives = hasNext ? fetched.subList(0, command.size()) : fetched;

        final List<ArchiveSummaryResult> items = new ArrayList<>(archives.size());
        Instant urlExpiresAt = null;
        for (final CollageArchive archive : archives) {
            final PresignedUrl thumbnailUrl = storage.createViewUrl(archive.getThumbnailKey());
            items.add(ArchiveSummaryResult.from(archive, thumbnailUrl));
            urlExpiresAt = earlier(urlExpiresAt, thumbnailUrl.expiresAt());
        }
        final String nextCursor = hasNext ? nextCursor(archives.getLast()) : null;
        return new ArchivePageResult(items, nextCursor, hasNext, urlExpiresAt);
    }

    public ArchiveDetailResult getDetail(final Long memberId, final Long archiveId) {
        final CollageArchive archive = repository.findByIdAndMemberId(archiveId, memberId)
                .orElseThrow(() -> new BusinessException(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
        return ArchiveDetailResult.from(archive, storage.createViewUrl(archive.getImageKey()));
    }

    private static String nextCursor(final CollageArchive last) {
        return new ArchiveCursor(last.getSavedAt(), last.getArchiveId()).encode();
    }

    private static Instant earlier(final Instant current, final Instant candidate) {
        return current == null || candidate.isBefore(current) ? candidate : current;
    }
}
