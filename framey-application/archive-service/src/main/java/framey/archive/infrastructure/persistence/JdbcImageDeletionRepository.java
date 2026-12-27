package framey.archive.infrastructure.persistence;

import static framey.archive.infrastructure.persistence.query.ImageDeletionQueries.CLAIM_NEXT;
import static framey.archive.infrastructure.persistence.query.ImageDeletionQueries.DELETE;
import static framey.archive.infrastructure.persistence.query.ImageDeletionQueries.INSERT;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.ImageDeletion;
import framey.archive.application.port.out.ImageDeletionRepository;
import lombok.RequiredArgsConstructor;

/**
 * 호출한 쪽의 JPA 트랜잭션에 함께 참여한다.
 */
@Repository
@RequiredArgsConstructor
public class JdbcImageDeletionRepository implements ImageDeletionRepository {

    private final JdbcClient jdbcClient;

    @Override
    public void schedule(final Long memberId, final UUID workId, final List<ArchiveImageKeys> keys,
            final Instant now) {
        for (final ArchiveImageKeys pair : keys) {
            jdbcClient.sql(INSERT)
                    .param("memberId", memberId)
                    .param("workId", workId)
                    .param("imageKey", pair.image())
                    .param("thumbnailKey", pair.thumbnail())
                    .param("now", Timestamp.from(now))
                    .update();
        }
    }

    @Override
    public Optional<ImageDeletion> claimNext(final Instant now) {
        return jdbcClient.sql(CLAIM_NEXT)
                .param("now", Timestamp.from(now))
                .query((row, index) -> new ImageDeletion(
                        row.getLong("deletion_id"),
                        row.getLong("member_id"),
                        row.getObject("work_id", UUID.class),
                        new ArchiveImageKeys(row.getString("image_key"), row.getString("thumbnail_key")),
                        row.getInt("attempts")))
                .optional();
    }

    @Override
    public void complete(final Long deletionId) {
        jdbcClient.sql(DELETE).param("deletionId", deletionId).update();
    }
}
