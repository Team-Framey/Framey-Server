package framey.archive.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import framey.archive.domain.model.CollageArchive;
import framey.archive.infrastructure.persistence.query.CollageArchiveQueries;

public interface CollageArchiveJpaRepository extends JpaRepository<CollageArchive, Long> {

    @Query(CollageArchiveQueries.FIRST_PAGE)
    List<CollageArchive> findFirstPage(@Param("memberId") Long memberId, Limit limit);

    @Query(CollageArchiveQueries.NEXT_PAGE)
    List<CollageArchive> findNextPage(
            @Param("memberId") Long memberId,
            @Param("savedAt") Instant savedAt,
            @Param("archiveId") Long archiveId,
            Limit limit
    );

    Optional<CollageArchive> findByArchiveIdAndMemberId(Long archiveId, Long memberId);
}
