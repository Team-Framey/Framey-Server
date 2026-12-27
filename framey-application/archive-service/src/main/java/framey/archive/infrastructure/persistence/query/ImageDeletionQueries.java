package framey.archive.infrastructure.persistence.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ImageDeletionQueries {

    public static final String INSERT = """
            INSERT INTO archive_image_deletion
                (member_id, work_id, image_key, thumbnail_key, next_attempt_at, created_at)
            VALUES (:memberId, :workId, :imageKey, :thumbnailKey, :now, :now)
            """;

    // 다음 시도는 1분, 2분, 4분 순으로 늘고 1시간을 넘지 않는다
    public static final String CLAIM_NEXT = """
            UPDATE archive_image_deletion
            SET attempts = attempts + 1,
                next_attempt_at = CAST(:now AS timestamptz)
                    + make_interval(secs => LEAST(3600, 60 * power(2, LEAST(attempts, 6))))
            WHERE deletion_id = (
                SELECT deletion_id
                FROM archive_image_deletion
                WHERE next_attempt_at <= :now
                ORDER BY next_attempt_at, deletion_id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            )
            RETURNING deletion_id, member_id, work_id, image_key, thumbnail_key, attempts
            """;

    public static final String DELETE = "DELETE FROM archive_image_deletion WHERE deletion_id = :deletionId";
}
