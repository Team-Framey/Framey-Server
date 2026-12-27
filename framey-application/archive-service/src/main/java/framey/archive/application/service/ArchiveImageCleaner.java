package framey.archive.application.service;

import java.time.Clock;
import java.util.Optional;

import org.springframework.stereotype.Service;

import framey.archive.application.dto.ImageDeletion;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.ImageDeletionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 지울 대상으로 남겨 둔 파일을 S3에서 지운다. S3를 호출하는 동안 DB 트랜잭션을 열지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveImageCleaner {

    private final ImageDeletionRepository deletions;
    private final CollageArchiveRepository archives;
    private final ArchiveImageStorage storage;
    private final Clock clock;

    /**
     * 하나라도 실패하면 S3 장애로 보고 이번 회차를 멈춘다. 실패한 대상은 간격을 늘려 다시 시도한다.
     */
    public void clean(final int maxCount) {
        for (int count = 0; count < maxCount; count++) {
            final Optional<ImageDeletion> claimed = deletions.claimNext(clock.instant());
            if (claimed.isEmpty() || !delete(claimed.get())) {
                return;
            }
        }
    }

    private boolean delete(final ImageDeletion deletion) {
        try {
            if (isInUse(deletion)) {
                log.warn("보관함이 쓰고 있는 파일이라 지우지 않습니다. deletionId={}", deletion.deletionId());
            } else {
                storage.delete(deletion.keys().all());
            }
            deletions.complete(deletion.deletionId());
            return true;
        } catch (RuntimeException e) {
            if (deletion.attempts() >= 10) {
                log.error("[ARCHIVE_IMAGE_DELETE_FAILED] deletionId={} attempts={}", deletion.deletionId(),
                        deletion.attempts(), e);
            } else {
                log.warn("보관함 파일 삭제에 실패해 다시 시도합니다. deletionId={} attempts={}", deletion.deletionId(),
                        deletion.attempts(), e);
            }
            return false;
        }
    }

    /**
     * 커밋 결과를 모르는 오류 뒤에도 정리 대상을 남기므로, 실제로는 저장된 파일일 수 있다.
     */
    private boolean isInUse(final ImageDeletion deletion) {
        return archives.findByMemberIdAndWorkId(deletion.memberId(), deletion.workId())
                .filter(archive -> archive.getImageKey().equals(deletion.keys().image()))
                .isPresent();
    }
}
