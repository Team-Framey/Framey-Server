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
}
