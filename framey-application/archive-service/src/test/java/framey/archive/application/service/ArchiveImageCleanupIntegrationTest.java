package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageDeletion;
import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.SaveArchiveCommand;
import framey.archive.application.dto.SaveArchiveResult;
import framey.archive.application.dto.UploadId;
import framey.archive.application.port.out.ImageDeletionRepository;
import framey.archive.support.ArchiveApiTestSupport;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchiveImageCleanupIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Autowired
    private ArchiveSaveService saveService;
    @Autowired
    private ArchiveDeleteService deleteService;
    @Autowired
    private ArchiveImageCleaner cleaner;
    @Autowired
    private ImageDeletionRepository deletions;
    @Autowired
    private TransactionTemplate transaction;

    private final List<String> deletedFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM archive_image_deletion");
        when(storage.find(anyString())).thenAnswer(invocation -> Optional.of(
                ((String) invocation.getArgument(0)).endsWith("image")
                        ? new ImageFile("image/jpeg", 2048) : new ImageFile("image/png", 512)));
        doAnswer(invocation -> deletedFiles.addAll(invocation.<Collection<String>>getArgument(0)))
                .when(storage).delete(anyCollection());
    }

    @Test
    @DisplayName("새로 저장하면 임시 파일만, 교체하면 임시 파일과 교체 전 파일이 지워진다")
    void cleansUploadsAndReplacedFiles() {
        final UUID workId = UUID.randomUUID();
        final SaveArchiveCommand first = command(workId, BASE.plusSeconds(1));
        final SaveArchiveCommand second = command(workId, BASE.plusSeconds(2));
        saveService.save(first);
        final List<String> firstFiles = savedFiles(workId);

        saveService.save(second);
        verify(storage, never()).delete(anyCollection());
        cleaner.clean(100);

        final List<String> expected = new ArrayList<>(firstFiles);
        expected.addAll(tempFiles(first));
        expected.addAll(tempFiles(second));
        assertThat(deletedFiles).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(deletedFiles).doesNotContainAnyElementsOf(savedFiles(workId));
        assertThat(pending()).isZero();
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 기록이 남고 정해진 시각이 지난 뒤 다시 지운다")
    void retriesAfterFailure() {
        final SaveArchiveResult saved = saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(1)));
        cleaner.clean(100);
        deleteService.delete(memberId, saved.archiveId());
        deletedFiles.clear();
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE)).when(storage).delete(anyCollection());

        cleaner.clean(100);
        cleaner.clean(100);

        assertThat(jdbc.queryForObject("SELECT attempts FROM archive_image_deletion", Integer.class)).isOne();
        jdbc.update("UPDATE archive_image_deletion SET next_attempt_at = now()");
        doAnswer(invocation -> deletedFiles.addAll(invocation.<Collection<String>>getArgument(0)))
                .when(storage).delete(anyCollection());
        cleaner.clean(100);

        assertThat(deletedFiles).hasSize(2);
        assertThat(pending()).isZero();
    }

    @Test
    @DisplayName("삭제가 롤백되면 항목도 남고 파일도 지울 대상이 되지 않는다")
    void rollsBackTogether() {
        final long archiveId = rows.insert(memberId, 1, BASE);

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            deleteService.delete(memberId, archiveId);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(rows.count(memberId)).isOne();
        assertThat(pending()).isZero();
    }

    @Test
    @DisplayName("다시 시도하는 간격은 1분부터 두 배씩 늘고 1시간을 넘지 않는다")
    void backsOffUpToOneHour() {
        final Instant now = Instant.parse("2026-12-27T00:00:00Z");
        deletions.schedule(memberId, UUID.randomUUID(), List.of(new ArchiveImageKeys("i", "t")), now);
        final List<Long> delays = new ArrayList<>();

        for (int i = 0; i < 9; i++) {
            final ImageDeletion claimed = deletions.claimNext(now).orElseThrow();
            assertThat(claimed.attempts()).isEqualTo(i + 1);
            delays.add(jdbc.queryForObject("SELECT next_attempt_at FROM archive_image_deletion", Timestamp.class)
                    .toInstant().getEpochSecond() - now.getEpochSecond());
            assertThat(deletions.claimNext(now)).isEmpty();
            jdbc.update("UPDATE archive_image_deletion SET next_attempt_at = ?", Timestamp.from(now));
        }

        assertThat(delays).containsExactly(60L, 120L, 240L, 480L, 960L, 1920L, 3600L, 3600L, 3600L);
    }

    @Test
    @DisplayName("S3 삭제는 DB 트랜잭션 밖에서 호출한다")
    void deletesOutsideTransaction() {
        final List<Boolean> transactionActive = new ArrayList<>();
        doAnswer(invocation -> transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive()))
                .when(storage).delete(anyCollection());
        saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(1)));

        cleaner.clean(100);

        assertThat(transactionActive).containsExactly(false);
    }

    private SaveArchiveCommand command(final UUID workId, final Instant issuedAt) {
        return new SaveArchiveCommand(memberId, workId, UploadId.issue(issuedAt).value(), 1L, "Simple");
    }

    private List<String> tempFiles(final SaveArchiveCommand command) {
        return ArchiveImageKeys.upload(memberId, command.workId(), UploadId.parse(command.uploadId())).all();
    }

    private List<String> savedFiles(final UUID workId) {
        return jdbc.queryForObject("SELECT image_key, thumbnail_key FROM collage_archive WHERE work_id = ?",
                (row, index) -> List.of(row.getString(1), row.getString(2)), workId);
    }

    private int pending() {
        return jdbc.queryForObject("SELECT count(*) FROM archive_image_deletion", Integer.class);
    }
}
