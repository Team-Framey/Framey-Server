package framey.archive.application.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.RecordArchiveCommand;
import framey.archive.application.dto.SaveArchiveCommand;
import framey.archive.application.dto.SaveArchiveResult;
import framey.archive.application.dto.SaveOutcome;
import framey.archive.application.dto.UploadId;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * S3 확인·복사는 트랜잭션 밖에서 하고 DB 기록만 ArchiveRecorder의 짧은 트랜잭션에서 한다.
 * 같은 클래스 안의 호출에는 @Transactional이 적용되지 않으므로 둘을 합치지 않는다.
 */
@Slf4j
@Service
@Validated
@RequiredArgsConstructor
public class ArchiveSaveService {

    private final ArchiveImageStorage storage;
    private final ArchiveRecorder recorder;
    private final CollageArchiveRepository repository;
    private final ConcurrentSaveLimiter limiter;

    public SaveArchiveResult save(@Valid final SaveArchiveCommand command) {
        return limiter.run(() -> saveUpload(command));
    }

    private SaveArchiveResult saveUpload(final SaveArchiveCommand command) {
        final UploadId uploadId = UploadId.parse(command.uploadId());
        final ArchiveImageKeys temp = ArchiveImageKeys.upload(command.memberId(), command.workId(), uploadId);

        // 임시 파일이 지워진 뒤의 재시도도 성공해야 하므로 파일 확인보다 먼저 본다
        final Optional<SaveArchiveResult> settled = findSettled(command, uploadId);
        if (settled.isPresent()) {
            if (settled.get().outcome() == SaveOutcome.STALE) {
                discard(command, List.of(temp));
            }
            return settled.get();
        }
        try {
            ArchiveImageRules.validate(findUpload(temp.image()), findUpload(temp.thumbnail()));
            return copyAndRecord(command, uploadId, temp);
        } catch (BusinessException e) {
            if (e.getErrorCode() != ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND) {
                throw e;
            }
            // 겹친 재시도가 먼저 저장을 끝내고 임시 파일이 지워졌을 수 있다. 그 결과가 있으면 돌려준다
            return findSettled(command, uploadId).orElseThrow(() -> e);
        }
    }

    private SaveArchiveResult copyAndRecord(final SaveArchiveCommand command, final UploadId uploadId,
            final ArchiveImageKeys temp) {
        final ArchiveImageKeys target = ArchiveImageKeys.archive(command.memberId(), command.workId(), uploadId,
                UUID.randomUUID());
        try {
            storage.copy(temp.image(), target.image());
            storage.copy(temp.thumbnail(), target.thumbnail());
            return recorder.record(new RecordArchiveCommand(command.memberId(), command.workId(), uploadId,
                    command.themeId(), command.themeName(), temp, target));
        } catch (RuntimeException e) {
            // target은 이 요청만 쓰는 경로라 정리해도 다른 요청에 영향이 없다
            discard(command, isFull(e) ? List.of(temp, target) : List.of(target));
            throw e;
        }
    }

    private Optional<SaveArchiveResult> findSettled(final SaveArchiveCommand command, final UploadId uploadId) {
        return repository.findByMemberIdAndWorkId(command.memberId(), command.workId())
                .flatMap(archive -> settledOutcome(archive, command, uploadId)
                        .map(outcome -> SaveArchiveResult.of(archive, outcome)));
    }

    private static Optional<SaveOutcome> settledOutcome(final CollageArchive archive,
            final SaveArchiveCommand command, final UploadId uploadId) {
        if (ArchiveImageKeys.isArchivedFrom(archive.getImageKey(), command.memberId(), command.workId(), uploadId)) {
            return Optional.of(SaveOutcome.ALREADY_SAVED);
        }
        return uploadId.issuedAt().isBefore(archive.getSavedAt()) ? Optional.of(SaveOutcome.STALE) : Optional.empty();
    }

    private ImageFile findUpload(final String key) {
        return storage.find(key).orElseThrow(() -> new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
    }

    private static boolean isFull(final RuntimeException e) {
        return e instanceof BusinessException business && business.getErrorCode() == ArchiveErrorCode.ARCHIVE_FULL;
    }

    /**
     * 정리 대상을 남기지 못해도 원래 결과를 그대로 돌려준다. 남은 파일은 회원 파기 때 접두어 삭제로 지워진다.
     */
    private void discard(final SaveArchiveCommand command, final List<ArchiveImageKeys> keys) {
        try {
            recorder.discard(command.memberId(), command.workId(), keys);
        } catch (RuntimeException e) {
            log.error("[ARCHIVE_IMAGE_DISCARD_FAILED] keys={}", keys, e);
        }
    }
}
