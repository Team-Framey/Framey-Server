package framey.archive.infrastructure.persistence;

import java.util.List;
import java.util.Optional;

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
}
