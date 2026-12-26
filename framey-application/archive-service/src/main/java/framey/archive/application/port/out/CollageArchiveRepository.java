package framey.archive.application.port.out;

import java.util.List;
import java.util.Optional;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.domain.model.CollageArchive;

public interface CollageArchiveRepository {

    /**
     * 최신 저장 순(saved_at, archive_id 내림차순)으로 cursor 다음 항목을 최대 limit개 조회한다. cursor가 null이면 처음부터다.
     */
    List<CollageArchive> findPage(Long memberId, ArchiveCursor cursor, int limit);

    Optional<CollageArchive> findByIdAndMemberId(Long archiveId, Long memberId);
}
