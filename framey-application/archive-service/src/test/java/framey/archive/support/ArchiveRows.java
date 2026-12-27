package framey.archive.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트 DB를 여러 서비스와 함께 쓰므로 겹치지 않는 큰 회원 ID로 행을 만들고 테스트가 끝나면 지운다.
 */
public final class ArchiveRows {

    private static final String INSERT = """
            INSERT INTO collage_archive
                (member_id, work_id, slot_no, theme_id, theme_name, image_key, thumbnail_key, saved_at, created_at)
            VALUES (?, ?, ?, 1, ?, ?, ?, ?, now())
            RETURNING archive_id
            """;

    private final JdbcTemplate jdbc;

    public ArchiveRows(final JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static long newMemberId() {
        return ThreadLocalRandom.current().nextLong(1L << 50, Long.MAX_VALUE);
    }

    public long insert(final long memberId, final int slotNo, final Instant savedAt) {
        return insert(memberId, UUID.randomUUID(), slotNo, savedAt);
    }

    public long insert(final long memberId, final UUID workId, final int slotNo, final Instant savedAt) {
        final String prefix = "archives/" + memberId + "/" + workId + "/" + slotNo + "/";
        return jdbc.queryForObject(INSERT, Long.class, memberId, workId, slotNo, "Theme " + slotNo,
                prefix + "image", prefix + "thumbnail", Timestamp.from(savedAt));
    }

    public void fill(final long memberId, final int fromSlot, final int toSlot, final Instant savedAt) {
        jdbc.update("""
                INSERT INTO collage_archive
                    (member_id, work_id, slot_no, theme_id, theme_name, image_key, thumbnail_key, saved_at, created_at)
                SELECT ?, gen_random_uuid(), n, 1, 'Simple', 'image-' || n, 'thumb-' || n, ?, now()
                FROM generate_series(?, ?) AS n
                """, memberId, Timestamp.from(savedAt), fromSlot, toSlot);
    }

    public int count(final long memberId) {
        return jdbc.queryForObject("SELECT count(*) FROM collage_archive WHERE member_id = ?", Integer.class,
                memberId);
    }

    public void deleteAll(final long memberId) {
        jdbc.update("DELETE FROM collage_archive WHERE member_id = ?", memberId);
        jdbc.update("DELETE FROM archive_image_deletion WHERE member_id = ?", memberId);
    }
}
