package framey.archive.application.dto;

import java.util.List;
import java.util.UUID;

/**
 * 임시 경로(uploads/)는 S3 수명 주기 규칙으로 1일 후 삭제되고, 최종 경로(archives/)는 교체·삭제·파기 때 서버가 지운다.
 * 회원 ID를 앞에 두어 파기할 때 접두어 하나로 찾는다.
 */
public record ArchiveImageKeys(String image, String thumbnail) {

    private static final String UPLOAD_ROOT = "uploads/";
    private static final String ARCHIVE_ROOT = "archives/";

    public static ArchiveImageKeys upload(final Long memberId, final UUID workId, final UploadId uploadId) {
        return under(uploadPrefix(memberId), workId, uploadId);
    }

    public static ArchiveImageKeys archive(final Long memberId, final UUID workId, final UploadId uploadId) {
        return under(archivePrefix(memberId), workId, uploadId);
    }

    public static String uploadPrefix(final Long memberId) {
        return UPLOAD_ROOT + memberId + "/";
    }

    public static String archivePrefix(final Long memberId) {
        return ARCHIVE_ROOT + memberId + "/";
    }

    public List<String> all() {
        return List.of(image, thumbnail);
    }

    private static ArchiveImageKeys under(final String memberPrefix, final UUID workId, final UploadId uploadId) {
        final String directory = memberPrefix + workId + "/" + uploadId.value() + "/";
        return new ArchiveImageKeys(directory + "image", directory + "thumbnail");
    }
}
