package framey.messaging.application.service;

import framey.messaging.application.port.out.OutboxEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OutboxRelayTest {

    private static final int BATCH_SIZE = 100;

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);

    private final OutboxPublisher publisher = mock(OutboxPublisher.class);

    private final OutboxRelay relay = new OutboxRelay(repository, publisher);

    @Test
    @DisplayName("조회한 이벤트를 순서대로 발행한다")
    void publishesDueEvents() {
        givenDueEvents(1L, 2L, 3L);

        relay.relay(BATCH_SIZE);

        verify(repository).findDueIds(any(Instant.class), eq(BATCH_SIZE));

        final InOrder order = inOrder(publisher);

        order.verify(publisher).publish(1L);
        order.verify(publisher).publish(2L);
        order.verify(publisher).publish(3L);
        order.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("일부 이벤트 발행에 실패해도 나머지 이벤트를 처리한다")
    void continuesAfterFailure() {
        givenDueEvents(1L, 2L, 3L);

        doThrow(new IllegalStateException("publish failed"))
                .when(publisher)
                .publish(2L);

        relay.relay(BATCH_SIZE);

        final InOrder order = inOrder(publisher);

        order.verify(publisher).publish(1L);
        order.verify(publisher).publish(2L);
        order.verify(publisher).publish(3L);
        order.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("발행 대상이 없으면 메시지를 발행하지 않는다")
    void skipsWhenEmpty() {
        givenDueEvents();
        relay.relay(BATCH_SIZE);
        verifyNoInteractions(publisher);
    }

    private void givenDueEvents(final Long... ids) {
        when(repository.findDueIds(any(Instant.class), eq(BATCH_SIZE)))
                .thenReturn(List.of(ids));
    }
}
