package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import framey.archive.application.dto.PurgeMemberArchivesCommand;
import framey.archive.application.dto.PurgeResult;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchivePurgeServiceTest {

    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveRecorder recorder = mock(ArchiveRecorder.class);
    private final ArchivePurgeService service = new ArchivePurgeService(storage, recorder);

    private final PurgeMemberArchivesCommand command =
            new PurgeMemberArchivesCommand(UUID.randomUUID(), "member.purged", 7L);

    @Test
    @DisplayName("회원의 최종·임시 파일을 접두어로 지운 뒤 DB 항목을 지운다")
    void deletesFilesThenRows() {
        when(recorder.purge(command)).thenReturn(new PurgeResult(false, 3));

        final PurgeResult result = service.purge(command);

        assertThat(result).isEqualTo(new PurgeResult(false, 3));
        final InOrder order = inOrder(storage, recorder);
        order.verify(storage).deleteByPrefix("archives/7/");
        order.verify(storage).deleteByPrefix("uploads/7/");
        order.verify(recorder).purge(command);
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 DB를 건드리지 않고 예외를 그대로 던져 재시도하게 한다")
    void keepsRowsWhenStorageFails() {
        final BusinessException failure = new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        doThrow(failure).when(storage).deleteByPrefix("uploads/7/");

        assertThatThrownBy(() -> service.purge(command)).isSameAs(failure);
        verify(recorder, never()).purge(any());
    }
}
