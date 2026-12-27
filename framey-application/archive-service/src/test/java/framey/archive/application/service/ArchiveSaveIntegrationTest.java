package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.SaveArchiveCommand;
import framey.archive.application.dto.SaveArchiveResult;
import framey.archive.application.dto.SaveOutcome;
import framey.archive.application.dto.UploadId;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.support.ArchiveApiTestSupport;
import framey.web.exception.BusinessException;

class ArchiveSaveIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Autowired
    private ArchiveSaveService saveService;

    @BeforeEach
    void setUp() {
        when(storage.find(anyString())).thenAnswer(invocation -> Optional.of(
                ((String) invocation.getArgument(0)).endsWith("image")
                        ? new ImageFile("image/jpeg", 2048) : new ImageFile("image/png", 512)));
    }

    @Test
    @DisplayName("빈 칸이 1과 3이면 가장 작은 1번 칸에 저장한다")
    void usesSmallestEmptySlot() {
        rows.insert(memberId, 2, BASE);
        rows.fill(memberId, 4, 100, BASE);

        final SaveArchiveResult result = saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(1)));

        assertThat(result.outcome()).isEqualTo(SaveOutcome.CREATED);
        assertThat(slotOf(result.archiveId())).isEqualTo(1);
        assertThat(rows.count(memberId)).isEqualTo(99);
    }

    @Test
    @DisplayName("99개에서 서로 다른 작업 2개를 동시에 저장하면 하나만 성공하고 하나는 ARCHIVE_FULL이다")
    void onlyOneClaimsLastSlot() throws Exception {
        rows.fill(memberId, 1, 99, BASE);

        final List<Object> outcomes = runConcurrently(
                () -> saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(1))),
                () -> saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(2))));

        assertThat(outcomes).filteredOn(SaveArchiveResult.class::isInstance).hasSize(1);
        assertThat(outcomes).filteredOn(BusinessException.class::isInstance).singleElement()
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode())
                        .isEqualTo(ArchiveErrorCode.ARCHIVE_FULL));
        assertThat(rows.count(memberId)).isEqualTo(100);
    }

    @Test
    @DisplayName("90개에서 서로 다른 작업 5개를 동시에 저장하면 모두 성공하고 칸이 겹치지 않는다")
    void fiveConcurrentSavesAllSucceed() throws Exception {
        rows.fill(memberId, 1, 90, BASE);
        final List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            final Instant issuedAt = BASE.plusSeconds(i + 1);
            tasks.add(() -> saveService.save(command(UUID.randomUUID(), issuedAt)));
        }

        final List<Object> outcomes = runConcurrently(tasks.toArray(Callable[]::new));

        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome).isInstanceOf(SaveArchiveResult.class));
        assertThat(jdbc.queryForList("SELECT slot_no FROM collage_archive WHERE member_id = ? AND slot_no > 90",
                Integer.class, memberId)).containsExactlyInAnyOrder(91, 92, 93, 94, 95);
    }

    @Test
    @DisplayName("같은 작업을 동시에 저장하면 한 행만 남고 더 늦게 발급된 결과가 남는다")
    void sameWorkKeepsLatest() throws Exception {
        final UUID workId = UUID.randomUUID();
        final SaveArchiveCommand earlier = command(workId, BASE.plusSeconds(1));
        final SaveArchiveCommand later = command(workId, BASE.plusSeconds(2));

        final List<Object> outcomes = runConcurrently(() -> saveService.save(earlier), () -> saveService.save(later));

        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome).isInstanceOf(SaveArchiveResult.class));
        assertThat(rows.count(memberId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT image_key FROM collage_archive WHERE member_id = ?", String.class,
                memberId)).contains(later.uploadId());
        assertThat(jdbc.queryForObject("SELECT saved_at FROM collage_archive WHERE member_id = ?", Timestamp.class,
                memberId).toInstant()).isEqualTo(BASE.plusSeconds(2));
    }

    @Test
    @DisplayName("100개가 찬 상태에서도 기존 작업 교체는 성공하고 칸 번호와 archiveId가 유지된다")
    void replacesWhenFull() {
        final UUID workId = UUID.randomUUID();
        final long archiveId = rows.insert(memberId, workId, 50, BASE);
        rows.fill(memberId, 1, 49, BASE);
        rows.fill(memberId, 51, 100, BASE);

        final SaveArchiveResult result = saveService.save(command(workId, BASE.plusSeconds(1)));

        assertThat(result.outcome()).isEqualTo(SaveOutcome.REPLACED);
        assertThat(result.archiveId()).isEqualTo(archiveId);
        assertThat(result.savedAt()).isEqualTo(BASE.plusSeconds(1));
        assertThat(slotOf(archiveId)).isEqualTo(50);
        assertThat(rows.count(memberId)).isEqualTo(100);
    }

    @Test
    @DisplayName("같은 업로드 ID로 다시 저장하면 새로 쓰지 않고 이미 저장된 결과를 돌려준다")
    void retryReturnsSavedResult() {
        final SaveArchiveCommand command = command(UUID.randomUUID(), BASE.plusSeconds(1));
        final SaveArchiveResult first = saveService.save(command);

        final SaveArchiveResult retry = saveService.save(command);

        assertThat(retry).isEqualTo(new SaveArchiveResult(first.archiveId(), first.savedAt(),
                SaveOutcome.ALREADY_SAVED));
        assertThat(rows.count(memberId)).isEqualTo(1);
    }

    @Test
    @DisplayName("처리 중인 요청과 앱의 재시도가 겹쳐 임시 파일이 먼저 지워져도 두 요청 모두 같은 결과를 받는다")
    void overlappingRetryReturnsSameResult() {
        final SaveArchiveCommand command = command(UUID.randomUUID(), BASE.plusSeconds(1));
        final ArchiveImageKeys temp = ArchiveImageKeys.upload(memberId, command.workId(),
                UploadId.parse(command.uploadId()));
        final Set<String> uploaded = new HashSet<>(temp.all());
        final List<SaveArchiveResult> retried = new ArrayList<>();
        doAnswer(invocation -> {
            // 먼저 온 요청이 파일을 확인하고 복사하려는 순간에 재시도가 저장을 끝낸다
            if (retried.isEmpty()) {
                retried.add(null);
                retried.set(0, saveService.save(command));
            }
            if (!uploaded.contains(invocation.<String>getArgument(0))) {
                throw new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND);
            }
            return null;
        }).when(storage).copy(anyString(), anyString());
        doAnswer(invocation -> uploaded.removeAll(invocation.<Collection<String>>getArgument(0)))
                .when(storage).delete(anyCollection());

        final SaveArchiveResult result = saveService.save(command);

        assertThat(retried).singleElement().extracting(SaveArchiveResult::outcome).isEqualTo(SaveOutcome.CREATED);
        assertThat(result).isEqualTo(new SaveArchiveResult(retried.getFirst().archiveId(), BASE.plusSeconds(1),
                SaveOutcome.ALREADY_SAVED));
        assertThat(rows.count(memberId)).isEqualTo(1);
    }

    @Test
    @DisplayName("이전에 발급된 업로드로 저장하면 반영하지 않고 현재 결과를 돌려준다")
    void ignoresStaleUpload() {
        final UUID workId = UUID.randomUUID();
        final SaveArchiveResult latest = saveService.save(command(workId, BASE.plusSeconds(5)));

        final SaveArchiveResult stale = saveService.save(command(workId, BASE.plusSeconds(1)));

        assertThat(stale).isEqualTo(new SaveArchiveResult(latest.archiveId(), latest.savedAt(), SaveOutcome.STALE));
    }

    @Test
    @DisplayName("S3 확인·복사·삭제는 DB 트랜잭션 밖에서 호출한다")
    void callsStorageOutsideTransaction() {
        final List<Boolean> transactionActive = new CopyOnWriteArrayList<>();
        when(storage.find(anyString())).thenAnswer(invocation -> {
            transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
            return Optional.of(((String) invocation.getArgument(0)).endsWith("image")
                    ? new ImageFile("image/jpeg", 2048) : new ImageFile("image/png", 512));
        });
        doAnswer(invocation -> transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive()))
                .when(storage).copy(anyString(), anyString());
        doAnswer(invocation -> transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive()))
                .when(storage).delete(anyCollection());
        final UUID workId = UUID.randomUUID();

        saveService.save(command(workId, BASE.plusSeconds(1)));
        saveService.save(command(workId, BASE.plusSeconds(2)));

        assertThat(transactionActive).hasSize(10).containsOnly(false);
    }

    private SaveArchiveCommand command(final UUID workId, final Instant issuedAt) {
        return new SaveArchiveCommand(memberId, workId, UploadId.issue(issuedAt).value(), 1L, "Simple");
    }

    private int slotOf(final long archiveId) {
        return jdbc.queryForObject("SELECT slot_no FROM collage_archive WHERE archive_id = ?", Integer.class,
                archiveId);
    }

    @SafeVarargs
    private static List<Object> runConcurrently(final Callable<Object>... tasks) throws Exception {
        final CyclicBarrier start = new CyclicBarrier(tasks.length);
        try (var executor = Executors.newFixedThreadPool(tasks.length)) {
            final List<Future<Object>> futures = new ArrayList<>();
            for (final Callable<Object> task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            final List<Object> outcomes = new ArrayList<>();
            for (final Future<Object> future : futures) {
                try {
                    outcomes.add(future.get(20, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    outcomes.add(e.getCause());
                }
            }
            return outcomes;
        }
    }
}
