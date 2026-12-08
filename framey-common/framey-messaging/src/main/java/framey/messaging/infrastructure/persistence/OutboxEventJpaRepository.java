package framey.messaging.infrastructure.persistence;

import framey.messaging.domain.model.OutboxEvent;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEvent, Long> {

    @Query("""
            select e.id
            from OutboxEvent e
            where e.status = framey.messaging.domain.constant.OutboxStatus.PENDING
              and e.nextRetryAt <= :now
            order by e.nextRetryAt, e.id
            """)
    List<Long> findDueIds(
            @Param("now") Instant now,
            Limit limit
    );

    @Query(value = """
            select *
            from outbox_event
            where id = :id
              and status = 'PENDING'
              and next_retry_at <= :now
            for update skip locked
            """, nativeQuery = true)
    Optional<OutboxEvent> findDueByIdForUpdate(
            @Param("id") Long id,
            @Param("now") Instant now
    );

    @Query(value = """
            select *
            from outbox_event
            where id = :id
              and status = 'PENDING'
              and claim_token = :claimToken
            for update
            """, nativeQuery = true)
    Optional<OutboxEvent> findClaimedByIdForUpdate(
            @Param("id") Long id,
            @Param("claimToken") UUID claimToken
    );

    Optional<OutboxEvent> findByEventId(UUID eventId);

    @Modifying
    @Query(value = """
            delete from outbox_event
            where id in (
                select id
                from outbox_event
                where status = 'PUBLISHED'
                  and published_at < :threshold
                order by published_at, id
                limit :limit
                for update skip locked
            )
            """, nativeQuery = true)
    int deletePublishedBefore(
            @Param("threshold") Instant threshold,
            @Param("limit") int limit
    );
}
