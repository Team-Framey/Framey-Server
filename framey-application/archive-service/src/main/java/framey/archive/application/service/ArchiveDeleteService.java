package framey.archive.application.service;

import org.springframework.stereotype.Service;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.port.out.ArchiveImageStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * DB 삭제를 커밋한 뒤 파일을 지운다. 파일 삭제 실패는 요청을 실패시키지 않으며, 남은 파일은 회원 파기 때 접두어 삭제로 정리된다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveDeleteService {

    private final ArchiveRecorder recorder;
    private final ArchiveImageStorage storage;

    public void delete(final Long memberId, final Long archiveId) {
        final ArchiveImageKeys keys = recorder.delete(memberId, archiveId);
        try {
            storage.delete(keys.all());
        } catch (RuntimeException e) {
            log.error("[ARCHIVE_IMAGE_DELETE_FAILED] keys={}", keys.all(), e);
        }
    }
}
