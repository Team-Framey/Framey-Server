package framey.archive.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import framey.archive.application.dto.ArchiveCursor;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.domain.model.CollageArchive;
import framey.archive.support.ArchiveRows;

@SpringBootTest
@ActiveProfiles("test")
class CollageArchiveRepositoryIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00.000001Z");

    @Autowired
    private CollageArchiveRepository repository;
    @Autowired
    private JdbcTemplate jdbc;

    private ArchiveRows rows;
    private long memberId;
    private long otherMemberId;

    @BeforeEach
    void setUp() {
        rows = new ArchiveRows(jdbc);
        memberId = ArchiveRows.newMemberId();
        otherMemberId = ArchiveRows.newMemberId();
    }

    @AfterEach
    void tearDown() {
        rows.deleteAll(memberId);
        rows.deleteAll(otherMemberId);
    }

    @Test
    @DisplayName("최신 저장 순으로 정렬하고 저장 시각이 같으면 ID 내림차순으로 정렬한다")
    void ordersBySavedAtThenId() {
        final long oldest = rows.insert(memberId, 1, BASE);
        final long sameFirst = rows.insert(memberId, 2, BASE.plusSeconds(10));
        final long sameSecond = rows.insert(memberId, 3, BASE.plusSeconds(10));
        final long newest = rows.insert(memberId, 4, BASE.plusSeconds(20));

        final List<CollageArchive> page = repository.findPage(memberId, null, 10);

        assertThat(page).extracting(CollageArchive::getArchiveId)
                .containsExactly(newest, sameSecond, sameFirst, oldest);
    }

    @Test
    @DisplayName("같은 시각의 항목이 페이지 경계에 걸려도 빠지거나 겹치지 않는다")
    void pagesWithoutGapsOrDuplicates() {
        final List<Long> expected = new ArrayList<>();
        for (int slot = 1; slot <= 7; slot++) {
            final Instant savedAt = slot <= 5 ? BASE : BASE.plusNanos(1_000);
            expected.add(rows.insert(memberId, slot, savedAt));
        }
        final List<Long> seen = new ArrayList<>();
        ArchiveCursor cursor = null;
        do {
            final List<CollageArchive> page = repository.findPage(memberId, cursor, 3);
            page.forEach(archive -> seen.add(archive.getArchiveId()));
            final CollageArchive last = page.getLast();
            cursor = page.size() == 3 ? ArchiveCursor.decode(
                    new ArchiveCursor(last.getSavedAt(), last.getArchiveId()).encode()) : null;
        } while (cursor != null);

        assertThat(seen).hasSize(7).doesNotHaveDuplicates()
                .containsExactly(expected.get(6), expected.get(5), expected.get(4), expected.get(3),
                        expected.get(2), expected.get(1), expected.get(0));
    }

    @Test
    @DisplayName("다른 회원의 항목은 목록과 상세에 섞이지 않는다")
    void isolatesMembers() {
        final long mine = rows.insert(memberId, 1, BASE);
        final long others = rows.insert(otherMemberId, 1, BASE.plusSeconds(1));

        assertThat(repository.findPage(memberId, null, 10)).extracting(CollageArchive::getArchiveId)
                .containsExactly(mine);
        assertThat(repository.findPage(memberId, new ArchiveCursor(BASE.plusSeconds(5), Long.MAX_VALUE), 10))
                .extracting(CollageArchive::getArchiveId).containsExactly(mine);
        assertThat(repository.findByIdAndMemberId(mine, memberId)).isPresent();
        assertThat(repository.findByIdAndMemberId(others, memberId)).isEmpty();
    }
}
