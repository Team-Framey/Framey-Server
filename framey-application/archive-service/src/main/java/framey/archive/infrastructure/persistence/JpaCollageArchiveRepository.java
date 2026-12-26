package framey.archive.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.domain.model.CollageArchive;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class JpaCollageArchiveRepository implements CollageArchiveRepository {

    private final CollageArchiveJpaRepository jpaRepository;

    @Override
    public List<CollageArchive> findPage(final Long memberId, final ArchiveCursor cursor, final int limit) {
        if (cursor == null) {
            return jpaRepository.findFirstPage(memberId, Limit.of(limit));
        }
        return jpaRepository.findNextPage(memberId, cursor.savedAt(), cursor.archiveId(), Limit.of(limit));
    }

    @Override
    public Optional<CollageArchive> findByIdAndMemberId(final Long archiveId, final Long memberId) {
        return jpaRepository.findByArchiveIdAndMemberId(archiveId, memberId);
    }

    @Override
    public Optional<CollageArchive> findByMemberIdAndWorkId(final Long memberId, final UUID workId) {
        return jpaRepository.findByMemberIdAndWorkId(memberId, workId);
    }

    @Override
    public Optional<CollageArchive> findByMemberIdAndWorkIdForUpdate(final Long memberId, final UUID workId) {
        return jpaRepository.findForUpdate(memberId, workId);
    }

    @Override
    public Optional<CollageArchive> findByIdAndMemberIdForUpdate(final Long archiveId, final Long memberId) {
        return jpaRepository.findByIdForUpdate(archiveId, memberId);
    }

    @Override
    public boolean existsByMemberIdAndWorkId(final Long memberId, final UUID workId) {
        return jpaRepository.existsByMemberIdAndWorkId(memberId, workId);
    }

    @Override
    public Optional<Integer> findSmallestEmptySlot(final Long memberId) {
        return Optional.ofNullable(jpaRepository.findSmallestEmptySlot(memberId));
    }

    @Override
    public int insertIfAbsent(final CollageArchive archive, final Instant createdAt) {
        return jpaRepository.insertIfAbsent(archive.getMemberId(), archive.getWorkId(), archive.getSlotNo(),
                archive.getThemeId(), archive.getThemeName(), archive.getImageKey(), archive.getThumbnailKey(),
                archive.getSavedAt(), createdAt);
    }

    @Override
    public void delete(final CollageArchive archive) {
        jpaRepository.delete(archive);
    }

    @Override
    public int deleteAllByMemberId(final Long memberId) {
        return jpaRepository.deleteAllByMemberId(memberId);
    }
}
