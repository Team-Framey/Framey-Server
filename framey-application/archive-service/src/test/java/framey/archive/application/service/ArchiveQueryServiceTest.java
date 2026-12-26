package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.application.dto.ArchiveDetailResult;
import framey.archive.application.dto.ArchivePageResult;
import framey.archive.application.dto.GetArchivePageCommand;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.domain.model.CollageArchive;
import framey.web.exception.BusinessException;

class ArchiveQueryServiceTest {

    private static final long MEMBER_ID = 10L;
    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    private final CollageArchiveRepository repository = mock(CollageArchiveRepository.class);
    private final ArchiveImageStorage storage = mock(ArchiveImageStorage.class);
    private final ArchiveQueryService service = new ArchiveQueryService(repository, storage);

    @Test
    @DisplayName("요청 크기보다 하나 더 조회되면 다음 페이지가 있고 마지막 항목으로 커서를 만든다")
    void hasNextPage() {
        when(repository.findPage(eq(MEMBER_ID), isNull(), eq(3))).thenReturn(archives(3, 2, 1));
        givenViewUrls();

        final ArchivePageResult result = service.getPage(new GetArchivePageCommand(MEMBER_ID, null, 2));

        assertThat(result.items()).extracting("archiveId").containsExactly(3L, 2L);
        assertThat(result.hasNext()).isTrue();
        assertThat(ArchiveCursor.decode(result.nextCursor())).isEqualTo(new ArchiveCursor(savedAt(2), 2L));
    }

    @Test
    @DisplayName("요청 크기 이하로 조회되면 마지막 페이지이고 커서가 없다")
    void lastPage() {
        final ArchiveCursor cursor = new ArchiveCursor(savedAt(5), 5L);
        when(repository.findPage(MEMBER_ID, cursor, 3)).thenReturn(archives(2, 1));
        givenViewUrls();

        final ArchivePageResult result = service.getPage(new GetArchivePageCommand(MEMBER_ID, cursor.encode(), 2));

        assertThat(result.items()).extracting("archiveId").containsExactly(2L, 1L);
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    @DisplayName("목록에는 썸네일 조회 주소만 담고 가장 먼저 만료되는 시각을 함께 준다")
    void usesThumbnailUrls() {
        when(repository.findPage(eq(MEMBER_ID), isNull(), eq(21))).thenReturn(archives(2, 1));
        when(storage.createViewUrl("thumb-2")).thenReturn(new PresignedUrl("https://s3/thumb-2", BASE.plusSeconds(60)));
        when(storage.createViewUrl("thumb-1")).thenReturn(new PresignedUrl("https://s3/thumb-1", BASE.plusSeconds(30)));

        final ArchivePageResult result = service.getPage(new GetArchivePageCommand(MEMBER_ID, null, 20));

        assertThat(result.items()).extracting("thumbnailUrl").containsExactly("https://s3/thumb-2", "https://s3/thumb-1");
        assertThat(result.urlExpiresAt()).isEqualTo(BASE.plusSeconds(30));
    }

    @Test
    @DisplayName("빈 보관함은 오류 없이 빈 목록과 만료 시각 없음으로 응답한다")
    void emptyArchive() {
        when(repository.findPage(eq(MEMBER_ID), isNull(), eq(21))).thenReturn(List.of());

        final ArchivePageResult result = service.getPage(new GetArchivePageCommand(MEMBER_ID, " ", 20));

        assertThat(result.items()).isEmpty();
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
        assertThat(result.urlExpiresAt()).isNull();
        verifyNoInteractions(storage);
    }

    @Test
    @DisplayName("상세는 원본 이미지 조회 주소와 만료 시각을 준다")
    void detail() {
        when(repository.findByIdAndMemberId(1L, MEMBER_ID)).thenReturn(Optional.of(archive(1)));
        when(storage.createViewUrl("image-1")).thenReturn(new PresignedUrl("https://s3/image-1", BASE));

        final ArchiveDetailResult result = service.getDetail(MEMBER_ID, 1L);

        assertThat(result.archiveId()).isEqualTo(1L);
        assertThat(result.themeName()).isEqualTo("Theme 1");
        assertThat(result.savedAt()).isEqualTo(savedAt(1));
        assertThat(result.imageUrl()).isEqualTo("https://s3/image-1");
        assertThat(result.urlExpiresAt()).isEqualTo(BASE);
        verify(storage).createViewUrl("image-1");
    }

    @Test
    @DisplayName("없거나 다른 회원의 항목은 ARCHIVE_NOT_FOUND로 거부한다")
    void detailNotFound() {
        when(repository.findByIdAndMemberId(1L, MEMBER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDetail(MEMBER_ID, 1L))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ArchiveErrorCode.ARCHIVE_NOT_FOUND));
        verifyNoInteractions(storage);
    }

    private void givenViewUrls() {
        when(storage.createViewUrl(anyString()))
                .thenAnswer(invocation -> new PresignedUrl("https://s3/" + invocation.getArgument(0), BASE));
    }

    private static List<CollageArchive> archives(final long... ids) {
        return LongStream.of(ids).mapToObj(ArchiveQueryServiceTest::archive).toList();
    }

    private static CollageArchive archive(final long id) {
        return CollageArchive.restore(id, MEMBER_ID, UUID.randomUUID(), (int) id, 0L, 1L, "Theme " + id,
                "image-" + id, "thumb-" + id, savedAt(id));
    }

    private static Instant savedAt(final long id) {
        return BASE.plusSeconds(id);
    }
}
