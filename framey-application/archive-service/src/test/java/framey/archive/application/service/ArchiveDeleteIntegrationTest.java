package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.SaveArchiveCommand;
import framey.archive.application.dto.SaveArchiveResult;
import framey.archive.application.dto.SaveOutcome;
import framey.archive.application.dto.UploadId;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.support.ArchiveApiTestSupport;
import framey.web.exception.BusinessException;

class ArchiveDeleteIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Autowired
    private ArchiveDeleteService deleteService;
    @Autowired
    private ArchiveSaveService saveService;

    @BeforeEach
    void setUp() {
        when(storage.find(anyString())).thenAnswer(invocation -> Optional.of(
                ((String) invocation.getArgument(0)).endsWith("image")
                        ? new ImageFile("image/jpeg", 2048) : new ImageFile("image/png", 512)));
    }

    @Test
    @DisplayName("100개에서 하나를 지우면 그 칸 번호로 새 작업이 저장된다")
    void reusesDeletedSlot() {
        rows.fill(memberId, 1, 36, BASE);
        final long deleted = rows.insert(memberId, 37, BASE);
        rows.fill(memberId, 38, 100, BASE);

        deleteService.delete(memberId, deleted);
        final SaveArchiveResult saved = saveService.save(command(UUID.randomUUID(), BASE.plusSeconds(1)));

        assertThat(saved.outcome()).isEqualTo(SaveOutcome.CREATED);
        assertThat(jdbc.queryForObject("SELECT slot_no FROM collage_archive WHERE archive_id = ?", Integer.class,
                saved.archiveId())).isEqualTo(37);
        assertThat(rows.count(memberId)).isEqualTo(100);
    }

    @Test
    @DisplayName("지우면 S3를 호출하지 않고 그 항목의 파일을 지울 대상으로 남긴다")
    void schedulesFilesWithoutCallingStorage() {
        final long archiveId = rows.insert(memberId, 1, BASE);
        final String imageKey = jdbc.queryForObject("SELECT image_key FROM collage_archive WHERE archive_id = ?",
                String.class, archiveId);

        deleteService.delete(memberId, archiveId);

        assertThat(jdbc.queryForList("SELECT image_key FROM archive_image_deletion WHERE member_id = ?", String.class,
                memberId)).containsExactly(imageKey);
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("이미 지운 항목을 다시 지우면 ARCHIVE_NOT_FOUND이다")
    void deletingTwiceIsNotFound() {
        final long archiveId = rows.insert(memberId, 1, BASE);
        deleteService.delete(memberId, archiveId);

        assertThatThrownBy(() -> deleteService.delete(memberId, archiveId))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
    }

    @Test
    @DisplayName("다른 회원의 항목은 지우지 않고 ARCHIVE_NOT_FOUND이다")
    void cannotDeleteOthersArchive() {
        final long othersArchive = rows.insert(otherMemberId, 1, BASE);

        assertThatThrownBy(() -> deleteService.delete(memberId, othersArchive))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
        assertThat(rows.count(otherMemberId)).isOne();
    }

    @Test
    @DisplayName("삭제와 교체가 동시에 일어나도 오류 없이 하나의 결과로 끝난다")
    void deleteAndReplaceConcurrently() throws Exception {
        for (int round = 0; round < 10; round++) {
            final UUID workId = UUID.randomUUID();
            final SaveArchiveResult first = saveService.save(command(workId, BASE.plusSeconds(round * 10L)));
            final SaveArchiveCommand replace = command(workId, BASE.plusSeconds(round * 10L + 1));

            final List<Object> outcomes = runConcurrently(
                    () -> {
                        deleteService.delete(memberId, first.archiveId());
                        return "deleted";
                    },
                    () -> saveService.save(replace));

            assertThat(outcomes).doesNotHaveAnyElementsOfTypes(Throwable.class);
            final List<String> keys = jdbc.queryForList(
                    "SELECT image_key FROM collage_archive WHERE member_id = ? AND work_id = ?", String.class,
                    memberId, workId);
            assertThat(keys).hasSizeLessThanOrEqualTo(1);
            keys.forEach(key -> assertThat(key).contains(replace.uploadId()));
        }
    }

    private SaveArchiveCommand command(final UUID workId, final Instant issuedAt) {
        return new SaveArchiveCommand(memberId, workId, UploadId.issue(issuedAt).value(), 1L, "Simple");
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
