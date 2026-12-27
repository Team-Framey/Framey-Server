package framey.archive.infrastructure.persistence.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 첫 페이지와 다음 페이지를 나눈다. ":cursor is null or ..." 형태는 PostgreSQL에서 타입 추론 오류와 인덱스 미사용을 부른다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CollageArchiveQueries {

    public static final String FIRST_PAGE = """
            select a from CollageArchive a
            where a.memberId = :memberId
            order by a.savedAt desc, a.archiveId desc
            """;

    public static final String NEXT_PAGE = """
            select a from CollageArchive a
            where a.memberId = :memberId
              and (a.savedAt < :savedAt or (a.savedAt = :savedAt and a.archiveId < :archiveId))
            order by a.savedAt desc, a.archiveId desc
            """;

    public static final String FIND_BY_MEMBER_ID_AND_WORK_ID_FOR_UPDATE = """
            select a from CollageArchive a
            where a.memberId = :memberId
              and a.workId = :workId
            """;

    public static final String FIND_BY_ID_AND_MEMBER_ID_FOR_UPDATE = """
            select a from CollageArchive a
            where a.archiveId = :archiveId
              and a.memberId = :memberId
            """;

    public static final String DELETE_ALL_BY_MEMBER_ID = """
            delete from CollageArchive a
            where a.memberId = :memberId
            """;

    public static final String SMALLEST_EMPTY_SLOT = """
            SELECT min(slot.n)
            FROM generate_series(1, 100) AS slot(n)
            WHERE NOT EXISTS (
                SELECT 1 FROM collage_archive a WHERE a.member_id = :memberId AND a.slot_no = slot.n
            )
            """;

    // 대상 없는 ON CONFLICT는 (회원, 작업)과 (회원, 칸) 유니크 제약 모두에 적용된다
    public static final String INSERT_IF_ABSENT = """
            INSERT INTO collage_archive
                (member_id, work_id, slot_no, version, theme_id, theme_name, image_key, thumbnail_key,
                 saved_at, created_at)
            VALUES (:memberId, :workId, :slotNo, 0, :themeId, :themeName, :imageKey, :thumbnailKey,
                    :savedAt, :createdAt)
            ON CONFLICT DO NOTHING
            """;
}
