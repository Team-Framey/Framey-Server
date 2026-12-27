package framey.archive.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.RecordArchiveCommand;
import framey.archive.application.dto.RecordResult;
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

    public SaveArchiveResult save(@Valid final SaveArchiveCommand command) {
        final UploadId uploadId = UploadId.parse(command.uploadId());
        final ArchiveImageKeys temp = ArchiveImageKeys.upload(command.memberId(), command.workId(), uploadId);
        final ArchiveImageKeys target = ArchiveImageKeys.archive(command.memberId(), command.workId(), uploadId);

        // 임시 파일이 지워진 뒤의 재시도도 성공해야 하므로 파일 확인보다 먼저 본다
        final Optional<SaveArchiveResult> settled = settledWithoutCopy(command, uploadId, target);
        if (settled.isPresent()) {
            deleteQuietly(temp.all());
            return settled.get();
        }

        try {
            copyUpload(temp, target);
        } catch (BusinessException e) {
            if (e.getErrorCode() != ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND) {
                throw e;
            }
            // 겹친 재시도가 먼저 저장을 끝내고 임시 파일을 지웠을 수 있다. 그 결과가 있으면 돌려준다
            final SaveArchiveResult saved = settledWithoutCopy(command, uploadId, target).orElseThrow(() -> e);
            if (saved.outcome() == SaveOutcome.STALE) {
                deleteQuietly(target.all());
            }
            return saved;
        }

        final RecordResult recorded;
        try {
            recorded = recorder.record(new RecordArchiveCommand(command.memberId(), command.workId(),
                    uploadId.issuedAt(), command.themeId(), command.themeName(), target));
        } catch (BusinessException e) {
            // 원인을 모르는 오류에서는 지우지 않는다. 같은 업로드 ID의 다른 요청이 이미 저장했을 수 있다
            if (e.getErrorCode() == ArchiveErrorCode.ARCHIVE_FULL) {
                deleteQuietly(concat(temp.all(), target.all()));
            }
            throw e;
        }
        deleteQuietly(leftovers(recorded, temp, target));
        return SaveArchiveResult.from(recorded);
    }

    private Optional<SaveArchiveResult> settledWithoutCopy(final SaveArchiveCommand command, final UploadId uploadId,
            final ArchiveImageKeys target) {
        final Optional<CollageArchive> current = repository.findByMemberIdAndWorkId(command.memberId(),
                command.workId());
        if (current.isEmpty()) {
            return Optional.empty();
        }
        final CollageArchive archive = current.get();
        if (archive.getImageKey().equals(target.image())) {
            return Optional.of(new SaveArchiveResult(archive.getArchiveId(), archive.getSavedAt(),
                    SaveOutcome.ALREADY_SAVED));
        }
        if (uploadId.issuedAt().isBefore(archive.getSavedAt())) {
            return Optional.of(new SaveArchiveResult(archive.getArchiveId(), archive.getSavedAt(), SaveOutcome.STALE));
        }
        return Optional.empty();
    }

    private void copyUpload(final ArchiveImageKeys temp, final ArchiveImageKeys target) {
        final ImageFile image = findUpload(temp.image());
        final ImageFile thumbnail = findUpload(temp.thumbnail());
        ArchiveImageRules.validate(image, thumbnail);
        storage.copy(temp.image(), target.image());
        storage.copy(temp.thumbnail(), target.thumbnail());
    }

    private ImageFile findUpload(final String key) {
        return storage.find(key).orElseThrow(() -> new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
    }

    private static List<String> leftovers(final RecordResult recorded, final ArchiveImageKeys temp,
            final ArchiveImageKeys target) {
        return switch (recorded.outcome()) {
            case CREATED, ALREADY_SAVED -> temp.all();
            case REPLACED -> concat(temp.all(), recorded.replacedKeys().all());
            case STALE -> concat(temp.all(), target.all());
        };
    }

    private void deleteQuietly(final List<String> keys) {
        try {
            storage.delete(keys);
        } catch (RuntimeException e) {
            log.error("[ARCHIVE_IMAGE_DELETE_FAILED] keys={}", keys, e);
        }
    }

    private static List<String> concat(final List<String> first, final List<String> second) {
        final List<String> keys = new ArrayList<>(first);
        keys.addAll(second);
        return keys;
    }
}
