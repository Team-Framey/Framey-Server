package framey.archive.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    Optional<CollageArchive> findByMemberIdAndWorkId(Long memberId, UUID workId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CollageArchive a where a.memberId = :memberId and a.workId = :workId")
    Optional<CollageArchive> findForUpdate(@Param("memberId") Long memberId, @Param("workId") UUID workId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CollageArchive a where a.archiveId = :archiveId and a.memberId = :memberId")
    Optional<CollageArchive> findByIdForUpdate(@Param("archiveId") Long archiveId, @Param("memberId") Long memberId);

    boolean existsByMemberIdAndWorkId(Long memberId, UUID workId);

    @Modifying
    @Query("delete from CollageArchive a where a.memberId = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);

    @Query(value = CollageArchiveQueries.SMALLEST_EMPTY_SLOT, nativeQuery = true)
    Integer findSmallestEmptySlot(@Param("memberId") Long memberId);

    @Modifying
    @Query(value = CollageArchiveQueries.INSERT_IF_ABSENT, nativeQuery = true)
    int insertIfAbsent(
            @Param("memberId") Long memberId,
            @Param("workId") UUID workId,
            @Param("slotNo") int slotNo,
            @Param("themeId") Long themeId,
            @Param("themeName") String themeName,
            @Param("imageKey") String imageKey,
            @Param("thumbnailKey") String thumbnailKey,
            @Param("savedAt") Instant savedAt,
            @Param("createdAt") Instant createdAt
    );
}
