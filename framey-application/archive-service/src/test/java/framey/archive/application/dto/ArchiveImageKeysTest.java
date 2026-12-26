package framey.archive.application.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ArchiveImageKeysTest {

    private static final UUID WORK_ID = UUID.fromString("0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d");
    private static final UploadId UPLOAD_ID = UploadId.parse("1798333323456-5f0c8a4e-1c3b-4d2a-8e7f-9a0b1c2d3e4f");

    @Test
    @DisplayName("임시 키는 uploads/{회원}/{작업}/{업로드}/ 아래에 이미지와 썸네일을 둔다")
    void uploadKeys() {
        final ArchiveImageKeys keys = ArchiveImageKeys.upload(7L, WORK_ID, UPLOAD_ID);

        assertThat(keys.image()).isEqualTo("uploads/7/" + WORK_ID + "/" + UPLOAD_ID.value() + "/image");
        assertThat(keys.thumbnail()).isEqualTo("uploads/7/" + WORK_ID + "/" + UPLOAD_ID.value() + "/thumbnail");
    }

    @Test
    @DisplayName("최종 키는 archives/{회원}/{작업}/{업로드}/ 아래에 이미지와 썸네일을 둔다")
    void archiveKeys() {
        final ArchiveImageKeys keys = ArchiveImageKeys.archive(7L, WORK_ID, UPLOAD_ID);

        assertThat(keys.image()).isEqualTo("archives/7/" + WORK_ID + "/" + UPLOAD_ID.value() + "/image");
        assertThat(keys.thumbnail()).isEqualTo("archives/7/" + WORK_ID + "/" + UPLOAD_ID.value() + "/thumbnail");
        assertThat(keys.all()).containsExactly(keys.image(), keys.thumbnail());
    }

    @Test
    @DisplayName("회원 접두어는 '/'로 끝나 다른 회원 ID를 접두어로 포함하지 않는다")
    void memberPrefixes() {
        assertThat(ArchiveImageKeys.archivePrefix(1L)).isEqualTo("archives/1/");
        assertThat(ArchiveImageKeys.uploadPrefix(1L)).isEqualTo("uploads/1/");
        assertThat("archives/10/x").doesNotStartWith(ArchiveImageKeys.archivePrefix(1L));
    }

    @Test
    @DisplayName("저장된 키가 어떤 업로드 ID로 만들어졌는지 구분한다")
    void sameUpload() {
        final ArchiveImageKeys keys = ArchiveImageKeys.archive(7L, WORK_ID, UPLOAD_ID);
        final ArchiveImageKeys other = ArchiveImageKeys.archive(7L, WORK_ID,
                UploadId.issue(Instant.parse("2026-12-27T00:00:00Z")));

        assertThat(keys.equals(ArchiveImageKeys.archive(7L, WORK_ID, UPLOAD_ID))).isTrue();
        assertThat(keys.equals(other)).isFalse();
    }
}
