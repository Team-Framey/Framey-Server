package framey.archive.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageDeletion;

public interface ImageDeletionRepository {

    void schedule(Long memberId, UUID workId, List<ArchiveImageKeys> keys, Instant now);

    /**
     * 시도할 시각이 된 대상 하나를 가져오면서 다음 시도 시각을 뒤로 미룬다. 그래서 처리하다 서버가 꺼져도 나중에 다시 시도된다.
     */
    Optional<ImageDeletion> claimNext(Instant now);

    void complete(Long deletionId);
}
