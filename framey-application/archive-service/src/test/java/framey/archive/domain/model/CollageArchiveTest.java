package framey.archive.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CollageArchiveTest {

    @Test
    @DisplayName("다시 저장해도 회원, 작업, 칸 번호는 유지하고 저장 결과만 바꾼다")
    void resaveReplacesOnlySnapshot() {
        final UUID workId = UUID.randomUUID();
        final CollageArchive archive = CollageArchive.restore(
                2L,
                1L,
                workId,
                57,
                3L,
                2L,
                "original",
                "image",
                "thumbnail",
                Instant.EPOCH
        );
        final Instant resavedAt = Instant.EPOCH.plusSeconds(60);

        archive.resave(
                3L,
                "new theme",
                "new image",
                "new thumbnail",
                resavedAt
        );

        assertThat(archive.getArchiveId()).isEqualTo(2L);
        assertThat(archive.getVersion()).isEqualTo(3L);
        assertThat(archive.getMemberId()).isEqualTo(1L);
        assertThat(archive.getWorkId()).isEqualTo(workId);
        assertThat(archive.getSlotNo()).isEqualTo(57);
        assertThat(archive.getThemeId()).isEqualTo(3L);
        assertThat(archive.getThemeName()).isEqualTo("new theme");
        assertThat(archive.getImageKey()).isEqualTo("new image");
        assertThat(archive.getThumbnailKey()).isEqualTo("new thumbnail");
        assertThat(archive.getSavedAt()).isEqualTo(resavedAt);
    }

    @Test
    @DisplayName("새 보관함은 ID 없이 버전 0으로 만든다")
    void createsNewArchiveWithoutId() {
        final CollageArchive archive = CollageArchive.of(
                1L,
                UUID.randomUUID(),
                57,
                2L,
                "theme",
                "image",
                "thumbnail",
                Instant.EPOCH
        );

        assertThat(archive.getArchiveId()).isNull();
        assertThat(archive.getVersion()).isZero();
        assertThat(archive.getMemberId()).isEqualTo(1L);
        assertThat(archive.getSavedAt()).isEqualTo(Instant.EPOCH);
    }
}
