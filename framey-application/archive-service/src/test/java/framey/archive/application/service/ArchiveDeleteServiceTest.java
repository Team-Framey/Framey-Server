package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchiveDeleteServiceTest {

    private static final ArchiveImageKeys KEYS =
            new ArchiveImageKeys("archives/7/w/u/image", "archives/7/w/u/thumbnail");

    private final ArchiveRecorder recorder = mock(ArchiveRecorder.class);
    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveDeleteService service = new ArchiveDeleteService(recorder, storage);

    @Test
    @DisplayName("DB에서 먼저 지운 뒤 그 항목의 파일을 지운다")
    void deletesRowThenFiles() {
        when(recorder.delete(7L, 1L)).thenReturn(KEYS);

        service.delete(7L, 1L);

        final InOrder order = inOrder(recorder, storage);
        order.verify(recorder).delete(7L, 1L);
        order.verify(storage).delete(KEYS.all());
    }

    @Test
    @DisplayName("DB 삭제가 실패하면 파일을 지우지 않는다")
    void keepsFilesWhenRowDeleteFails() {
        when(recorder.delete(7L, 1L)).thenThrow(new BusinessException(ArchiveErrorCode.ARCHIVE_NOT_FOUND));

        assertThatThrownBy(() -> service.delete(7L, 1L)).isInstanceOf(BusinessException.class);
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("파일 삭제가 실패해도 삭제 요청은 성공으로 끝난다")
    void succeedsWhenFileDeleteFails() {
        when(recorder.delete(7L, 1L)).thenReturn(KEYS);
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE)).when(storage).delete(anyCollection());

        assertThatCode(() -> service.delete(7L, 1L)).doesNotThrowAnyException();
    }
}
