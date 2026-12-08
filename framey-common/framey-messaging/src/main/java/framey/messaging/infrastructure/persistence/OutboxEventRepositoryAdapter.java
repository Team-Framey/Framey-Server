package framey.messaging.infrastructure.persistence;

import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.domain.model.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public class OutboxEventRepositoryAdapter implements OutboxEventRepository {

    private final OutboxEventJpaRepository jpaRepository;

    @Override
    public OutboxEvent save(final OutboxEvent event) {
        return jpaRepository.save(event);
    }

    @Override
    public List<Long> findDueIds(final Instant now, final int limit) {
        return jpaRepository.findDueIds(now, Limit.of(limit));
    }

    @Override
    public Optional<OutboxEvent> findDueByIdForUpdate(
            final Long id,
            final Instant now
    ) {
        return jpaRepository.findDueByIdForUpdate(id, now);
    }

    @Override
    public Optional<OutboxEvent> findClaimedByIdForUpdate(
            final Long id,
            final UUID claimToken
    ) {
        return jpaRepository.findClaimedByIdForUpdate(id, claimToken);
    }

    @Override
    public int deletePublishedBefore(final Instant threshold, final int limit) {
        return jpaRepository.deletePublishedBefore(threshold, limit);
    }
}
