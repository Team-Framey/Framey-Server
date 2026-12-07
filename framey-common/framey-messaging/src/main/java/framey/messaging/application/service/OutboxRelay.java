package framey.messaging.application.service;

import framey.messaging.application.port.out.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;

@Slf4j
@RequiredArgsConstructor
public class OutboxRelay {

    private final OutboxEventRepository repository;
    private final OutboxPublisher publisher;

    public void relay(final int batchSize) {
        for (final Long id : repository.findDueIds(
                Instant.now(),
                batchSize
        )) {
            try {
                publisher.publish(id);
            } catch (RuntimeException e) {
                log.error(
                        "Outbox 릴레이 처리 실패 - id={}",
                        id,
                        e
                );
            }
        }
    }
}
