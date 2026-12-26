package framey.archive.application.service;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.PurgeMemberArchivesCommand;
import framey.archive.application.dto.PurgeResult;
import framey.archive.application.port.out.ArchiveImageStorage;
import lombok.RequiredArgsConstructor;

/**
 * S3를 먼저 지우고 DB를 지운다. S3 삭제가 실패하면 예외를 그대로 던져 DB를 건드리지 않으므로 다시 처리할 수 있고,
 * 같은 이벤트를 여러 번 처리해도 결과가 같다.
 */
@Service
@Validated
@RequiredArgsConstructor
public class ArchivePurgeService {

    private final ArchiveImageStorage storage;
    private final ArchiveRecorder recorder;

    public PurgeResult purge(@Valid final PurgeMemberArchivesCommand command) {
        storage.deleteByPrefix(ArchiveImageKeys.archivePrefix(command.memberId()));
        storage.deleteByPrefix(ArchiveImageKeys.uploadPrefix(command.memberId()));
        return recorder.purge(command);
    }
}
