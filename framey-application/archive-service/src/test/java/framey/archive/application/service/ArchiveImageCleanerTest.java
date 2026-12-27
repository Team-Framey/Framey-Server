package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageDeletion;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.ImageDeletionRepository;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchiveImageCleanerTest {

    private static final Instant NOW = Instant.parse("2026-12-27T00:00:00Z");
    private static final UUID WORK_ID = UUID.randomUUID();

    private final ImageDeletionRepository deletions = mock(ImageDeletionRepository.class);
    private final CollageArchiveRepository archives = mock(CollageArchiveRepository.class);
    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveImageCleaner cleaner = new ArchiveImageCleaner(deletions, archives, storage,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(archives.findByMemberIdAndWorkId(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("파일을 지운 뒤에 기록을 지우고 남은 대상이 없으면 끝낸다")
    void deletesFilesThenRecord() {
        final ImageDeletion first = deletion(1L);
        final ImageDeletion second = deletion(2L);
        when(deletions.claimNext(NOW)).thenReturn(Optional.of(first), Optional.of(second), Optional.empty());

        cleaner.clean(10);

        final InOrder order = inOrder(storage, deletions);
        order.verify(storage).delete(first.keys().all());
        order.verify(deletions).complete(1L);
        order.verify(storage).delete(second.keys().all());
        order.verify(deletions).complete(2L);
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 기록을 남겨 다음에 다시 시도하고 이번 회차는 멈춘다")
    void keepsRecordAndStopsOnFailure() {
        when(deletions.claimNext(NOW)).thenReturn(Optional.of(deletion(1L)), Optional.of(deletion(2L)));
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE)).when(storage).delete(anyCollection());

        assertThatCode(() -> cleaner.clean(10)).doesNotThrowAnyException();

        verify(deletions, never()).complete(any());
        verify(deletions, times(1)).claimNext(NOW);
    }

    @Test
    @DisplayName("보관함이 쓰고 있는 파일이면 지우지 않고 기록만 지운다")
    void neverDeletesFilesInUse() {
        final ImageDeletion deletion = deletion(1L);
        when(deletions.claimNext(NOW)).thenReturn(Optional.of(deletion), Optional.empty());
        when(archives.findByMemberIdAndWorkId(7L, WORK_ID)).thenReturn(Optional.of(CollageArchive.restore(1L, 7L,
                WORK_ID, 1, 0L, 3L, "Simple", deletion.keys().image(), deletion.keys().thumbnail(), NOW)));

        cleaner.clean(10);

        verify(storage, never()).delete(anyCollection());
        verify(deletions).complete(1L);
    }

    @Test
    @DisplayName("한 회차에 정해진 개수까지만 처리한다")
    void stopsAtMaxCount() {
        when(deletions.claimNext(NOW)).thenAnswer(invocation -> Optional.of(deletion(1L)));

        cleaner.clean(3);

        verify(storage, times(3)).delete(anyCollection());
    }

    private static ImageDeletion deletion(final long id) {
        return new ImageDeletion(id, 7L, WORK_ID, new ArchiveImageKeys("a/" + id + "/image", "a/" + id + "/thumbnail"),
                1);
    }
}
