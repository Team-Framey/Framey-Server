package framey.messaging.application.port.out;

import framey.messaging.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OutboxEventRepository {

    OutboxEvent save(OutboxEvent event);

    List<Long> findDueIds(Instant now, int limit);

    Optional<OutboxEvent> findDueByIdForUpdate(Long id, Instant now);

    Optional<OutboxEvent> findClaimedByIdForUpdate(Long id, UUID claimToken);

    int deletePublishedBefore(Instant threshold, int limit);
}
