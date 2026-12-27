package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Collection;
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
import framey.web.exception.CommonErrorCode;

class ArchiveSaveServiceTest {

    private static final long MEMBER_ID = 7L;
    private static final UUID WORK_ID = UUID.randomUUID();
    private static final Instant ISSUED_AT = Instant.parse("2026-12-27T00:00:10Z");

    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveRecorder recorder = mock(ArchiveRecorder.class);
    private final CollageArchiveRepository repository = mock(CollageArchiveRepository.class);
    private final ArchiveSaveService service = new ArchiveSaveService(storage, recorder, repository);

    private final UploadId uploadId = UploadId.issue(ISSUED_AT);
    private final ArchiveImageKeys temp = ArchiveImageKeys.upload(MEMBER_ID, WORK_ID, uploadId);
    private final ArchiveImageKeys target = ArchiveImageKeys.archive(MEMBER_ID, WORK_ID, uploadId);
    private final SaveArchiveCommand command =
            new SaveArchiveCommand(MEMBER_ID, WORK_ID, uploadId.value(), 3L, "Simple");

    @BeforeEach
    void setUp() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(Optional.empty());
        when(storage.find(temp.image())).thenReturn(Optional.of(new ImageFile("image/jpeg", 2048)));
        when(storage.find(temp.thumbnail())).thenReturn(Optional.of(new ImageFile("image/png", 512)));
    }

    @Test
    @DisplayName("새로 저장하면 최종 경로로 복사한 뒤 기록하고 임시 파일만 지운다")
    void created() {
        when(recorder.record(any())).thenReturn(new RecordResult(SaveOutcome.CREATED, 1L, ISSUED_AT, null));

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.CREATED));
        final InOrder order = inOrder(storage, recorder);
        order.verify(storage).copy(temp.image(), target.image());
        order.verify(storage).copy(temp.thumbnail(), target.thumbnail());
        final ArgumentCaptor<RecordArchiveCommand> recorded = ArgumentCaptor.forClass(RecordArchiveCommand.class);
        order.verify(recorder).record(recorded.capture());
        order.verify(storage).delete(List.of(temp.image(), temp.thumbnail()));
        assertThat(recorded.getValue()).isEqualTo(new RecordArchiveCommand(MEMBER_ID, WORK_ID, ISSUED_AT, 3L,
                "Simple", target));
    }

    @Test
    @DisplayName("교체하면 임시 파일과 교체 전 최종 파일을 지운다")
    void replaced() {
        final ArchiveImageKeys old = ArchiveImageKeys.archive(MEMBER_ID, WORK_ID,
                UploadId.issue(ISSUED_AT.minusSeconds(60)));
        when(recorder.record(any())).thenReturn(new RecordResult(SaveOutcome.REPLACED, 1L, ISSUED_AT, old));

        final SaveArchiveResult result = service.save(command);

        assertThat(result.outcome()).isEqualTo(SaveOutcome.REPLACED);
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail(), old.image(),
                old.thumbnail());
    }

    @Test
    @DisplayName("같은 업로드 ID가 이미 저장됐으면 현재 결과를 돌려주고 임시 파일만 지운다")
    void alreadySavedWhileRecording() {
        when(recorder.record(any())).thenReturn(new RecordResult(SaveOutcome.ALREADY_SAVED, 1L, ISSUED_AT, null));

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail());
    }

    @Test
    @DisplayName("더 늦게 발급된 결과가 이미 있으면 현재 결과를 돌려주고 임시 파일과 방금 복사한 파일을 지운다")
    void staleWhileRecording() {
        final Instant newer = ISSUED_AT.plusSeconds(5);
        when(recorder.record(any())).thenReturn(new RecordResult(SaveOutcome.STALE, 1L, newer, null));

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, newer, SaveOutcome.STALE));
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail(), target.image(),
                target.thumbnail());
    }

    @Test
    @DisplayName("보관함이 가득 차면 임시 파일과 방금 복사한 파일을 지우고 ARCHIVE_FULL을 던진다")
    void fullWhileRecording() {
        when(recorder.record(any())).thenThrow(new BusinessException(ArchiveErrorCode.ARCHIVE_FULL));

        assertThatThrownBy(() -> service.save(command))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_FULL));
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail(), target.image(),
                target.thumbnail());
    }

    @Test
    @DisplayName("원인을 모르는 오류에서는 다른 요청이 저장했을 수 있으므로 파일을 지우지 않고 그대로 던진다")
    void keepsFilesOnUnknownFailure() {
        final RuntimeException failure = new IllegalStateException("db down");
        when(recorder.record(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.save(command)).isSameAs(failure);
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("저장 충돌이 반복돼 실패하면 파일을 지우지 않고 그대로 던진다")
    void keepsFilesOnSaveConflict() {
        when(recorder.record(any())).thenThrow(new BusinessException(ArchiveErrorCode.ARCHIVE_SAVE_CONFLICT));

        assertThatThrownBy(() -> service.save(command)).isInstanceOf(BusinessException.class);
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("파일 삭제에 실패해도 저장 결과는 그대로 성공으로 돌려준다")
    void ignoresDeleteFailure() {
        when(recorder.record(any())).thenReturn(new RecordResult(SaveOutcome.CREATED, 1L, ISSUED_AT, null));
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE)).when(storage).delete(anyCollection());

        assertThat(service.save(command).outcome()).isEqualTo(SaveOutcome.CREATED);
    }

    @Test
    @DisplayName("같은 업로드 ID로 이미 저장됐으면 임시 파일을 확인하지 않고 현재 결과를 돌려준다")
    void alreadySavedBeforeCopy() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(Optional.of(saved(target, ISSUED_AT)));
        when(storage.find(anyString())).thenReturn(Optional.empty());

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(storage, never()).copy(anyString(), anyString());
        verify(recorder, never()).record(any());
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail());
    }

    @Test
    @DisplayName("더 늦게 발급된 결과가 이미 저장돼 있으면 복사하지 않고 현재 결과를 돌려준다")
    void staleBeforeCopy() {
        final Instant newer = ISSUED_AT.plusSeconds(5);
        final ArchiveImageKeys current = ArchiveImageKeys.archive(MEMBER_ID, WORK_ID, UploadId.issue(newer));
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(Optional.of(saved(current, newer)));

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, newer, SaveOutcome.STALE));
        verify(storage, never()).copy(anyString(), anyString());
        verify(recorder, never()).record(any());
        assertThat(deletedKeys()).containsExactlyInAnyOrder(temp.image(), temp.thumbnail());
    }

    @Test
    @DisplayName("임시 파일이 하나라도 없으면 UPLOADED_IMAGE_NOT_FOUND로 거부하고 복사하지 않는다")
    void rejectsMissingUpload() {
        when(storage.find(temp.thumbnail())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(command))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
        verify(storage, never()).copy(anyString(), anyString());
    }

    @Test
    @DisplayName("같은 요청이 먼저 저장을 끝내고 임시 파일을 지웠으면 확인 단계에서 저장된 결과를 돌려준다")
    void returnsSavedResultWhenUploadVanishedBeforeFind() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.empty(), Optional.of(saved(target, ISSUED_AT)));
        when(storage.find(anyString())).thenReturn(Optional.empty());

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(recorder, never()).record(any());
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("같은 요청이 먼저 저장을 끝내고 임시 파일을 지웠으면 복사 단계에서도 저장된 결과를 돌려준다")
    void returnsSavedResultWhenUploadVanishedBeforeCopy() {
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.empty(), Optional.of(saved(target, ISSUED_AT)));
        doThrow(new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND))
                .when(storage).copy(temp.thumbnail(), target.thumbnail());

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, ISSUED_AT, SaveOutcome.ALREADY_SAVED));
        verify(recorder, never()).record(any());
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("임시 파일이 사라진 사이 더 늦은 업로드로 교체됐으면 현재 결과를 돌려주고 복사하던 파일도 지운다")
    void cleansPartialCopyWhenReplacedMeanwhile() {
        final Instant newer = ISSUED_AT.plusSeconds(5);
        final ArchiveImageKeys current = ArchiveImageKeys.archive(MEMBER_ID, WORK_ID, UploadId.issue(newer));
        when(repository.findByMemberIdAndWorkId(MEMBER_ID, WORK_ID))
                .thenReturn(Optional.empty(), Optional.of(saved(current, newer)));
        doThrow(new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND))
                .when(storage).copy(temp.thumbnail(), target.thumbnail());

        final SaveArchiveResult result = service.save(command);

        assertThat(result).isEqualTo(new SaveArchiveResult(1L, newer, SaveOutcome.STALE));
        assertThat(deletedKeys()).contains(target.image(), target.thumbnail())
                .doesNotContain(current.image(), current.thumbnail());
    }

    @Test
    @DisplayName("복사 중 임시 파일이 사라졌고 저장된 결과도 없으면 파일을 지우지 않고 UPLOADED_IMAGE_NOT_FOUND를 던진다")
    void rejectsWhenUploadVanishedWithoutSavedResult() {
        doThrow(new BusinessException(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND))
                .when(storage).copy(temp.image(), target.image());

        assertThatThrownBy(() -> service.save(command))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.UPLOADED_IMAGE_NOT_FOUND));
        verify(storage, never()).delete(anyCollection());
    }

    @Test
    @DisplayName("올라온 파일의 형식이나 크기가 어긋나면 INVALID_IMAGE로 거부하고 복사하지 않는다")
    void rejectsInvalidUpload() {
        when(storage.find(temp.image())).thenReturn(Optional.of(new ImageFile("image/gif", 2048)));

        assertThatThrownBy(() -> service.save(command))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.INVALID_IMAGE));
        verify(storage, never()).copy(anyString(), anyString());
    }

    @Test
    @DisplayName("업로드 ID 형식이 다르면 400 CM-005로 거부한다")
    void rejectsBrokenUploadId() {
        final SaveArchiveCommand broken = new SaveArchiveCommand(MEMBER_ID, WORK_ID, "broken", 3L, "Simple");

        assertThatThrownBy(() -> service.save(broken))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    @SuppressWarnings("unchecked")
    private List<String> deletedKeys() {
        final ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(storage, atLeastOnce()).delete(captor.capture());
        return captor.getAllValues().stream().flatMap(Collection::stream).toList();
    }

    private static CollageArchive saved(final ArchiveImageKeys keys, final Instant savedAt) {
        return CollageArchive.restore(1L, MEMBER_ID, WORK_ID, 1, 0L, 3L, "Simple", keys.image(), keys.thumbnail(),
                savedAt);
    }
}
