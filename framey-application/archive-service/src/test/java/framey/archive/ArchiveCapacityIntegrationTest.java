package framey.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ArchiveCapacityIntegrationTest {

    private static final String INSERT = """
            INSERT INTO collage_archive
                (member_id, work_id, slot_no, theme_id, theme_name, image_key, thumbnail_key, saved_at, created_at)
            """;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void onlyOneConcurrentSaveCanClaimTheLastSlot() throws Exception {
        final long memberId = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        final CyclicBarrier start = new CyclicBarrier(2);
        jdbc.update(INSERT + """
                SELECT ?, gen_random_uuid(), n, 1, 'Simple', 'image', 'thumb', now(), now()
                FROM generate_series(1, 99) AS n
                """, memberId);
        try (var executor = Executors.newFixedThreadPool(2)) {
            final var first = executor.submit(() -> claimLastSlot(memberId, start));
            final var second = executor.submit(() -> claimLastSlot(memberId, start));

            assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
            assertThatThrownBy(() -> insert(memberId, 101)).isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.update("UPDATE collage_archive SET saved_at = now() WHERE member_id = ? AND slot_no = 1",
                    memberId)).isOne();

            assertThat(jdbc.queryForObject("SELECT count(*) FROM collage_archive WHERE member_id = ?",
                    Integer.class, memberId)).isEqualTo(100);
        } finally {
            jdbc.update("DELETE FROM collage_archive WHERE member_id = ?", memberId);
        }
    }

    private int claimLastSlot(final long memberId, final CyclicBarrier start) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            return insert(memberId, 100);
        } catch (DuplicateKeyException e) {
            return 0;
        }
    }

    private int insert(final long memberId, final int slot) {
        return jdbc.update(
                INSERT + "VALUES (?, ?, ?, 1, 'Simple', 'image', 'thumb', now(), now())",
                memberId,
                UUID.randomUUID(),
                slot
        );
    }
}
