package framey.archive.application.service;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.ImageDeletionRepository;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;

/**
 * 항목 삭제와 파일 정리 대상 기록을 한 트랜잭션에서 한다. 파일은 정리 작업이 S3에서 지운다.
 */
@Service
@RequiredArgsConstructor
public class ArchiveDeleteService {

    private final CollageArchiveRepository repository;
    private final ImageDeletionRepository deletions;
    private final Clock clock;

    @Transactional
    public void delete(final Long memberId, final Long archiveId) {
        final CollageArchive archive = repository.findByIdAndMemberIdForUpdate(archiveId, memberId)
                .orElseThrow(() -> new BusinessException(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
        repository.delete(archive);
        deletions.schedule(memberId, archive.getWorkId(),
                List.of(new ArchiveImageKeys(archive.getImageKey(), archive.getThumbnailKey())), clock.instant());
    }
}
