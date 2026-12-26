package framey.archive.application.service;

import java.time.Clock;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.PurgeMemberArchivesCommand;
import framey.archive.application.dto.PurgeResult;
import framey.archive.application.dto.RecordArchiveCommand;
import framey.archive.application.dto.RecordResult;
import framey.archive.application.dto.SaveOutcome;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.ProcessedEventRepository;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;

/**
 * DB 기록만 맡는다. S3 호출은 하지 않는다.
 *
 * <p>동시 저장은 예외를 잡아 재시도하지 않고 충돌하면 0건을 돌려주는 INSERT로 처리한다. PostgreSQL은 제약 위반 예외가 나면
 * 그 트랜잭션을 더 쓸 수 없기 때문이다. INSERT가 0건이면 같은 작업이 먼저 저장됐거나 같은 칸을 다른 요청이 잡은 것이므로
 * 처음부터 다시 본다. 충돌할 때마다 적어도 한 요청은 성공하므로 같은 회원의 동시 저장 5개까지 모두 끝난다.
 */
@Service
@RequiredArgsConstructor
public class ArchiveRecorder {

    private final CollageArchiveRepository repository;
    private final ProcessedEventRepository processedEvents;
    private final Clock clock;

    @Transactional
    public RecordResult record(final RecordArchiveCommand command) {
        for (int attempt = 0; attempt < 5; attempt++) {
            final Optional<CollageArchive> existing = lockSaved(command);
            if (existing.isPresent()) {
                return applyTo(existing.get(), command);
            }
            final Optional<Integer> slot = repository.findSmallestEmptySlot(command.memberId());
            if (slot.isEmpty()) {
                // 앞의 잠금 조회 뒤에 같은 작업이 커밋되어 칸이 찼을 수 있다. 그 행이면 교체 규칙으로 처리한다
                return lockSaved(command).map(saved -> applyTo(saved, command))
                        .orElseThrow(() -> new BusinessException(ArchiveErrorCode.ARCHIVE_FULL));
            }
            if (repository.insertIfAbsent(newArchive(command, slot.get()), clock.instant()) == 1) {
                final CollageArchive created = lockSaved(command).orElseThrow(() ->
                        new IllegalStateException(ArchiveErrorCode.RECORDED_ARCHIVE_MISSING.getMessage()));
                return new RecordResult(SaveOutcome.CREATED, created.getArchiveId(), created.getSavedAt(), null);
            }
        }
        throw new BusinessException(ArchiveErrorCode.ARCHIVE_SAVE_CONFLICT);
    }

    /**
     * 지운 항목의 파일 키를 돌려준다. 파일은 커밋 뒤 호출하는 쪽에서 지운다.
     */
    @Transactional
    public ArchiveImageKeys delete(final Long memberId, final Long archiveId) {
        final CollageArchive archive = repository.findByIdAndMemberIdForUpdate(archiveId, memberId)
                .orElseThrow(() -> new BusinessException(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
        repository.delete(archive);
        return new ArchiveImageKeys(archive.getImageKey(), archive.getThumbnailKey());
    }

    /**
     * 처리 기록과 회원 항목 전체 삭제를 한 트랜잭션에서 한다. 이미 처리한 이벤트면 건너뛴다.
     */
    @Transactional
    public PurgeResult purge(final PurgeMemberArchivesCommand command) {
        if (!processedEvents.markProcessed(command.eventId(), command.eventType(), clock.instant())) {
            return new PurgeResult(true, 0);
        }
        return new PurgeResult(false, repository.deleteAllByMemberId(command.memberId()));
    }

    private Optional<CollageArchive> lockSaved(final RecordArchiveCommand command) {
        return repository.findByMemberIdAndWorkIdForUpdate(command.memberId(), command.workId());
    }

    private static RecordResult applyTo(final CollageArchive archive, final RecordArchiveCommand command) {
        if (archive.getImageKey().equals(command.keys().image())) {
            return new RecordResult(SaveOutcome.ALREADY_SAVED, archive.getArchiveId(), archive.getSavedAt(), null);
        }
        if (command.savedAt().isBefore(archive.getSavedAt())) {
            return new RecordResult(SaveOutcome.STALE, archive.getArchiveId(), archive.getSavedAt(), null);
        }
        final ArchiveImageKeys replaced = new ArchiveImageKeys(archive.getImageKey(), archive.getThumbnailKey());
        archive.resave(command.themeId(), command.themeName(), command.keys().image(), command.keys().thumbnail(),
                command.savedAt());
        return new RecordResult(SaveOutcome.REPLACED, archive.getArchiveId(), command.savedAt(), replaced);
    }

    private static CollageArchive newArchive(final RecordArchiveCommand command, final int slotNo) {
        return CollageArchive.of(command.memberId(), command.workId(), slotNo, command.themeId(),
                command.themeName(), command.keys().image(), command.keys().thumbnail(), command.savedAt());
    }
}
