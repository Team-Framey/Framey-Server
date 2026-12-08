package framey.messaging.application.service;

import framey.messaging.application.port.out.OutboxEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxCleanerTest {

    private static final Duration RETENTION = Duration.ofDays(7);
    private static final int BATCH_SIZE = 1_000;
    private static final int MAX_BATCHES = 10;

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);

    private final OutboxCleaner cleaner = new OutboxCleaner(repository, TransactionOperations.withoutTransaction());

    @Test
    @DisplayName("삭제 대상이 남아 있으면 다음 배치를 처리한다")
    void deletesUntilExhausted() {
        when(repository.deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(BATCH_SIZE, BATCH_SIZE, 10);

        final int deleted = cleanUp();

        assertThat(deleted).isEqualTo(2_010);

        verify(repository, times(3))
                .deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE));
    }

    @Test
    @DisplayName("최대 배치 횟수에 도달하면 정리를 종료한다")
    void stopsAtMaxBatches() {
        when(repository.deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(BATCH_SIZE);

        final int deleted = cleanUp();

        assertThat(deleted).isEqualTo(BATCH_SIZE * MAX_BATCHES);

        verify(repository, times(MAX_BATCHES))
                .deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE));
    }

    @Test
    @DisplayName("삭제 대상이 없으면 정리를 종료한다")
    void stopsWhenEmpty() {
        when(repository.deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(0);

        final int deleted = cleanUp();

        assertThat(deleted).isZero();

        verify(repository)
                .deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE));
    }

    @Test
    @DisplayName("보관 기간을 기준으로 삭제 시각을 결정한다")
    void usesRetentionThreshold() {
        final Instant before = Instant.now();

        when(repository.deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(0);

        cleanUp();

        final Instant after = Instant.now();

        final ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);

        verify(repository)
                .deletePublishedBefore(captor.capture(), eq(BATCH_SIZE));

        assertThat(captor.getValue())
                .isBetween(before.minus(RETENTION), after.minus(RETENTION));
    }

    @Test
    @DisplayName("모든 배치에서 동일한 삭제 기준 시각을 사용한다")
    void usesSameThresholdForAllBatches() {
        when(repository.deletePublishedBefore(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(BATCH_SIZE, BATCH_SIZE, 0);

        cleanUp();

        final ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);

        verify(repository, times(3))
                .deletePublishedBefore(captor.capture(), eq(BATCH_SIZE));

        assertThat(captor.getAllValues())
                .containsOnly(captor.getValue());
    }

    private int cleanUp() {
        return cleaner.cleanUp(RETENTION, BATCH_SIZE, MAX_BATCHES);
    }
}
