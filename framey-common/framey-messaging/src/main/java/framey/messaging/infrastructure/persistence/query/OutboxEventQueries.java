package framey.messaging.infrastructure.persistence.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OutboxEventQueries {

    public static final String FIND_DUE_IDS = """
            select e.id
            from OutboxEvent e
            where e.status = framey.messaging.domain.constant.OutboxStatus.PENDING
              and e.nextRetryAt <= :now
            order by e.nextRetryAt, e.id
            """;

    public static final String FIND_DUE_BY_ID_FOR_UPDATE = """
            select *
            from outbox_event
            where id = :id
              and status = 'PENDING'
              and next_retry_at <= :now
            for update skip locked
            """;

    public static final String FIND_CLAIMED_BY_ID_FOR_UPDATE = """
            select *
            from outbox_event
            where id = :id
              and status = 'PENDING'
              and claim_token = :claimToken
            for update
            """;

    public static final String DELETE_PUBLISHED_BEFORE = """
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
            """;
}
