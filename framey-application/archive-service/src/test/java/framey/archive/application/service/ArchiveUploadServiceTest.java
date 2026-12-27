package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.CreateUploadUrlCommand;
import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.application.dto.UploadId;
import framey.archive.application.dto.UploadUrlResult;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.UploadLimiter;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;

class ArchiveUploadServiceTest {

    private static final long MEMBER_ID = 7L;
    private static final UUID WORK_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-27T00:00:00.123Z");
    private static final ImageFile IMAGE = new ImageFile("image/jpeg", 10L * 1024 * 1024);
    private static final ImageFile THUMBNAIL = new ImageFile("image/png", 1024 * 1024);

    private final CollageArchiveRepository repository = mock(CollageArchiveRepository.class);
    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final UploadLimiter uploadLimiter = mock(UploadLimiter.class);
    private final ArchiveUploadService service = new ArchiveUploadService(repository, storage,
            uploadLimiter, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("빈 칸이 있으면 임시 경로에 이미지·썸네일 업로드 주소를 발급한다")
    void issuesUploadUrls() {
        when(repository.existsByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(false);
        when(repository.findSmallestEmptySlot(MEMBER_ID)).thenReturn(Optional.of(3));
        when(storage.createUploadUrl(anyString(), any(ImageFile.class))).thenAnswer(invocation ->
                new PresignedUrl("https://s3/" + invocation.getArgument(0),
                        ((String) invocation.getArgument(0)).endsWith("image") ? NOW.plusSeconds(600)
                                : NOW.plusSeconds(599)));

        final UploadUrlResult result = service.createUploadUrls(
                new CreateUploadUrlCommand(MEMBER_ID, WORK_ID, IMAGE, THUMBNAIL));

        final UploadId uploadId = UploadId.parse(result.uploadId());
        assertThat(uploadId.issuedAt()).isEqualTo(NOW);
        final ArchiveImageKeys keys = ArchiveImageKeys.upload(MEMBER_ID, WORK_ID, uploadId);
        verify(storage).createUploadUrl(keys.image(), IMAGE);
        verify(storage).createUploadUrl(keys.thumbnail(), THUMBNAIL);
        assertThat(result.imageUploadUrl()).isEqualTo("https://s3/" + keys.image());
        assertThat(result.thumbnailUploadUrl()).isEqualTo("https://s3/" + keys.thumbnail());
        assertThat(result.expiresAt()).isEqualTo(NOW.plusSeconds(599));
    }

    @Test
    @DisplayName("보관함이 100개로 가득 찼고 새 작업이면 ARCHIVE_FULL로 거부한다")
    void rejectsNewWorkWhenFull() {
        when(repository.existsByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(false);
        when(repository.findSmallestEmptySlot(MEMBER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createUploadUrls(
                new CreateUploadUrlCommand(MEMBER_ID, WORK_ID, IMAGE, THUMBNAIL)))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_FULL));
        verifyNoInteractions(storage);
    }

    @Test
    @DisplayName("보관함이 가득 차도 이미 저장된 작업의 교체는 허용한다")
    void allowsExistingWorkWhenFull() {
        when(repository.existsByMemberIdAndWorkId(MEMBER_ID, WORK_ID)).thenReturn(true);
        when(storage.createUploadUrl(anyString(), any(ImageFile.class)))
                .thenReturn(new PresignedUrl("https://s3/x", NOW.plusSeconds(600)));

        final UploadUrlResult result = service.createUploadUrls(
                new CreateUploadUrlCommand(MEMBER_ID, WORK_ID, IMAGE, THUMBNAIL));

        assertThat(result.uploadId()).isNotBlank();
    }

    @Test
    @DisplayName("발급 한도를 넘으면 DB와 S3를 쓰지 않고 거부한다")
    void rejectsOverLimit() {
        doThrow(new TooManyRequestsException(CommonErrorCode.TOO_MANY_REQUESTS, 30)).when(uploadLimiter)
                .acquire(MEMBER_ID);

        assertThatThrownBy(() -> service.createUploadUrls(
                new CreateUploadUrlCommand(MEMBER_ID, WORK_ID, IMAGE, THUMBNAIL)))
                .isInstanceOf(TooManyRequestsException.class);
        verifyNoInteractions(storage, repository);
    }

    @ParameterizedTest
    @CsvSource({
            "image/gif, 100, image/png, 100",
            "image/jpeg, 0, image/png, 100",
            "image/jpeg, 10485761, image/png, 100",
            "image/jpeg, 100, image/webp, 100",
            "image/jpeg, 100, image/png, 1048577",
            "image/jpeg, 100, image/png, 0"
    })
    @DisplayName("JPEG·PNG가 아니거나 크기 제한(이미지 10MB, 썸네일 1MB)을 넘으면 INVALID_IMAGE로 거부한다")
    void rejectsInvalidFiles(final String imageType, final long imageLength, final String thumbnailType,
            final long thumbnailLength) {
        final CreateUploadUrlCommand command = new CreateUploadUrlCommand(MEMBER_ID, WORK_ID,
                new ImageFile(imageType, imageLength), new ImageFile(thumbnailType, thumbnailLength));

        assertThatThrownBy(() -> service.createUploadUrls(command))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.INVALID_IMAGE));
        verifyNoInteractions(storage, repository);
    }
}
