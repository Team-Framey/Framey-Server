package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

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
import framey.web.exception.CommonErrorCode;

class ArchiveSaveServiceTest {

    private static final long MEMBER_ID = 7L;
    private static final UUID WORK_ID = UUID.randomUUID();
    private static final Instant ISSUED_AT = Instant.parse("2026-12-27T00:00:10Z");
    private static final SaveArchiveResult CREATED = new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.CREATED);

    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveRecorder recorder = mock(ArchiveRecorder.class);
    private final CollageArchiveRepository repository = mock(CollageArchiveRepository.class);
    private final ArchiveSaveService service = new ArchiveSaveService(storage, recorder, repository,
            new ConcurrentSaveLimiter(20));

    private final UploadId uploadId = UploadId.issue(ISSUED_AT);
    private final ArchiveImageKeys temp = ArchiveImageKeys.upload(MEMBER_ID, WORK_ID, uploadId);
    private final SaveArchiveCommand command =
            new SaveArchiveCommand(MEMBER_ID, WORK_ID, uploadId.value(), 3L, "Simple");

    @BeforeEach
    void setUp() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(Optional.empty());
        when(storage.find(temp.image())).thenReturn(Optional.of(new ImageFile("image/jpeg", 2048)));
        when(storage.find(temp.thumbnail())).thenReturn(Optional.of(new ImageFile("image/png", 512)));
        when(recorder.record(any())).thenReturn(CREATED);
    }

    @Test
    @DisplayName("임시 파일을 최종 경로로 복사한 뒤 기록하고 S3 삭제는 직접 호출하지 않는다")
    void copiesThenRecords() {
        assertThat(service.save(command)).isEqualTo(CREATED);

        final RecordArchiveCommand recorded = recorded();
        assertThat(recorded).isEqualTo(new RecordArchiveCommand(MEMBER_ID, WORK_ID, uploadId, 3L, "Simple", temp,
                recorded.target()));
        assertThat(recorded.target().image())
                .startsWith("archives/7/" + WORK_ID + "/" + uploadId.value() + "/").endsWith("/image");
        final InOrder order = inOrder(storage, recorder);
        order.verify(storage).copy(temp.image(), recorded.target().image());
        order.verify(storage).copy(temp.thumbnail(), recorded.target().thumbnail());
        order.verify(recorder).record(recorded);
        verify(storage, never()).delete(anyCollection());
        verify(recorder, never()).discard(any(), any(), anyList());
    }

    @Test
    @DisplayName("같은 업로드를 다시 저장해도 복사할 때마다 다른 최종 경로를 쓴다")
    void usesNewTargetForEachCopy() {
        service.save(command);
        service.save(command);

        final ArgumentCaptor<RecordArchiveCommand> captor = ArgumentCaptor.forClass(RecordArchiveCommand.class);
        verify(recorder, times(2)).record(captor.capture());
        assertThat(captor.getAllValues()).extracting(RecordArchiveCommand::target).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("보관함이 가득 차면 임시 파일과 복사한 파일을 정리 대상으로 남기고 ARCHIVE_FULL을 던진다")
    void discardsAllWhenFull() {
        when(recorder.record(any())).thenThrow(new BusinessException(ArchiveErrorCode.ARCHIVE_FULL));

        assertThatThrownBy(() -> service.save(command)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_FULL));
        final ArchiveImageKeys target = recorded().target();
        verify(recorder).discard(MEMBER_ID, WORK_ID, List.of(temp, target));
    }

    @Test
    @DisplayName("기록하다 다른 오류가 나면 복사한 파일만 정리 대상으로 남기고 오류를 그대로 던진다")
    void discardsCopyOnUnknownFailure() {
        final RuntimeException failure = new IllegalStateException("db down");
        when(recorder.record(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.save(command)).isSameAs(failure);
        final ArchiveImageKeys target = recorded().target();
        verify(recorder).discard(MEMBER_ID, WORK_ID, List.of(target));
    }

    @Test
    @DisplayName("복사하다 S3 오류가 나면 복사한 파일을 정리 대상으로 남기고 기록하지 않는다")
    void discardsPartialCopy() {
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE))
                .when(storage).copy(eq(temp.thumbnail()), anyString());

        assertThatThrownBy(() -> service.save(command)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
        verify(recorder, never()).record(any());
        verify(recorder).discard(eq(MEMBER_ID), eq(WORK_ID), anyList());
    }

    @Test
    @DisplayName("정리 대상을 남기지 못해도 원래 오류를 던진다")
    void keepsOriginalFailureWhenDiscardFails() {
        when(recorder.record(any())).thenThrow(new BusinessException(ArchiveErrorCode.ARCHIVE_FULL));
        doThrow(new IllegalStateException("db down")).when(recorder).discard(any(), any(), anyList());

        assertThatThrownBy(() -> service.save(command)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_FULL));
    }

    @Test
    @DisplayName("같은 업로드가 이미 저장됐으면 임시 파일을 확인하지 않고 저장된 결과를 돌려준다")
    void returnsSavedResultOnRetry() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(Optional.of(saved(uploadId)));

        assertThat(service.save(command)).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(storage, never()).find(anyString());
        verify(recorder, never()).record(any());
    }

    @Test
    @DisplayName("더 늦게 발급된 결과가 이미 있으면 복사하지 않고 임시 파일만 정리 대상으로 남긴다")
    void ignoresStaleUpload() {
        final Instant newer = ISSUED_AT.plusSeconds(5);
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.of(saved(UploadId.issue(newer))));

        assertThat(service.save(command)).isEqualTo(new SaveArchiveResult(1L, newer, SaveOutcome.STALE));
        verify(storage, never()).copy(anyString(), anyString());
        verify(recorder).discard(MEMBER_ID, WORK_ID, List.of(temp));
    }

    @Test
    @DisplayName("겹친 재시도가 저장을 끝내고 임시 파일이 지워졌으면 확인 단계에서 저장된 결과를 돌려준다")
    void returnsSavedResultWhenUploadVanishedBeforeFind() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.empty(), Optional.of(saved(uploadId)));
        when(storage.find(anyString())).thenReturn(Optional.empty());

        assertThat(service.save(command)).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(recorder, never()).record(any());
    }

    @Test
    @DisplayName("겹친 재시도가 저장을 끝내고 임시 파일이 지워졌으면 복사 단계에서도 저장된 결과를 돌려준다")
    void returnsSavedResultWhenUploadVanishedBeforeCopy() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.empty(), Optional.of(saved(uploadId)));
        doThrow(new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND))
                .when(storage).copy(eq(temp.thumbnail()), anyString());

        assertThat(service.save(command)).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(recorder).discard(eq(MEMBER_ID), eq(WORK_ID), anyList());
    }

    @Test
    @DisplayName("임시 파일이 하나라도 없고 저장된 결과도 없으면 UPLOADED_IMAGE_NOT_FOUND로 거부한다")
    void rejectsMissingUpload() {
        when(storage.find(temp.thumbnail())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(command)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
        verify(storage, never()).copy(anyString(), anyString());
    }

    @Test
    @DisplayName("올라온 파일의 형식이나 크기가 어긋나면 INVALID_IMAGE로 거부하고 복사하지 않는다")
    void rejectsInvalidUpload() {
        when(storage.find(temp.image())).thenReturn(Optional.of(new ImageFile("image/gif", 2048)));

        assertThatThrownBy(() -> service.save(command)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.INVALID_IMAGE));
        verify(storage, never()).copy(anyString(), anyString());
    }

    @Test
    @DisplayName("업로드 ID 형식이 다르면 400 CM-005로 거부한다")
    void rejectsBrokenUploadId() {
        final SaveArchiveCommand broken = new SaveArchiveCommand(MEMBER_ID, WORK_ID, "broken", 3L, "Simple");

        assertThatThrownBy(() -> service.save(broken)).isInstanceOfSatisfying(BusinessException.class, e ->
                assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    private RecordArchiveCommand recorded() {
        final ArgumentCaptor<RecordArchiveCommand> captor = ArgumentCaptor.forClass(RecordArchiveCommand.class);
        verify(recorder).record(captor.capture());
        return captor.getValue();
    }

    private static CollageArchive saved(final UploadId savedUpload) {
        final ArchiveImageKeys keys = ArchiveImageKeys.archive(MEMBER_ID, WORK_ID, savedUpload, UUID.randomUUID());
        return CollageArchive.restore(1L, MEMBER_ID, WORK_ID, 1, 0L, 3L, "Simple", keys.image(), keys.thumbnail(),
                savedUpload.issuedAt());
    }
}
