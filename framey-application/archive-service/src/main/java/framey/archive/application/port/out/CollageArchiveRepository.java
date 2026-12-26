package framey.archive.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.domain.model.CollageArchive;

public interface CollageArchiveRepository {

    /**
     * 최신 저장 순(saved_at, archive_id 내림차순)으로 cursor 다음 항목을 최대 limit개 조회한다. cursor가 null이면 처음부터다.
     */
    List<CollageArchive> findPage(Long memberId, ArchiveCursor cursor, int limit);

    Optional<CollageArchive> findByIdAndMemberId(Long archiveId, Long memberId);

    Optional<CollageArchive> findByMemberIdAndWorkId(Long memberId, UUID workId);

    /**
     * 행 잠금(FOR UPDATE)으로 조회한다. 같은 트랜잭션에서 이 행을 일반 조회로 먼저 읽으면 영속성 컨텍스트의 옛 값이 반환된다.
     */
    Optional<CollageArchive> findByMemberIdAndWorkIdForUpdate(Long memberId, UUID workId);

    /**
     * 행 잠금(FOR UPDATE)으로 조회한다. 삭제와 교체는 이 잠금으로 순서가 정해진다.
     */
    Optional<CollageArchive> findByIdAndMemberIdForUpdate(Long archiveId, Long memberId);

    boolean existsByMemberIdAndWorkId(Long memberId, UUID workId);

    /**
     * 1~100 중 회원이 쓰지 않는 가장 작은 칸 번호. 모두 쓰고 있으면 빈 값이다.
     */
    Optional<Integer> findSmallestEmptySlot(Long memberId);

    /**
     * (회원, 작업)이나 (회원, 칸)이 이미 있으면 저장하지 않고 0을 돌려준다. 예외를 내지 않으므로 같은 트랜잭션을 계속 쓸 수 있다.
     */
    int insertIfAbsent(CollageArchive archive, Instant createdAt);

    void delete(CollageArchive archive);

    int deleteAllByMemberId(Long memberId);
}
