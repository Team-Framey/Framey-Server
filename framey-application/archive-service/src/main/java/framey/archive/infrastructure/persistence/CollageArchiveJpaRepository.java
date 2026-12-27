package framey.archive.infrastructure.persistence;

import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.DELETE_ALL_BY_MEMBER_ID;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.FIND_BY_ID_AND_MEMBER_ID_FOR_UPDATE;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.FIND_BY_MEMBER_ID_AND_WORK_ID_FOR_UPDATE;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.FIRST_PAGE;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.INSERT_IF_ABSENT;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.NEXT_PAGE;
import static framey.archive.infrastructure.persistence.query.CollageArchiveQueries.SMALLEST_EMPTY_SLOT;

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

public interface CollageArchiveJpaRepository extends JpaRepository<CollageArchive, Long> {

    @Query(FIRST_PAGE)
    List<CollageArchive> findFirstPage(@Param("memberId") Long memberId, Limit limit);

    @Query(NEXT_PAGE)
    List<CollageArchive> findNextPage(
            @Param("memberId") Long memberId,
            @Param("savedAt") Instant savedAt,
            @Param("archiveId") Long archiveId,
            Limit limit
    );

    Optional<CollageArchive> findByArchiveIdAndMemberId(Long archiveId, Long memberId);

    Optional<CollageArchive> findByMemberIdAndWorkId(Long memberId, UUID workId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(FIND_BY_MEMBER_ID_AND_WORK_ID_FOR_UPDATE)
    Optional<CollageArchive> findForUpdate(@Param("memberId") Long memberId, @Param("workId") UUID workId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(FIND_BY_ID_AND_MEMBER_ID_FOR_UPDATE)
    Optional<CollageArchive> findByIdForUpdate(@Param("archiveId") Long archiveId, @Param("memberId") Long memberId);

    boolean existsByMemberIdAndWorkId(Long memberId, UUID workId);

    @Modifying
    @Query(DELETE_ALL_BY_MEMBER_ID)
    int deleteAllByMemberId(@Param("memberId") Long memberId);

    @Query(value = SMALLEST_EMPTY_SLOT, nativeQuery = true)
    Integer findSmallestEmptySlot(@Param("memberId") Long memberId);

    @Modifying
    @Query(value = INSERT_IF_ABSENT, nativeQuery = true)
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
