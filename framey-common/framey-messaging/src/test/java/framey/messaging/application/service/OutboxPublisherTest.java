package framey.messaging.application.service;

import framey.messaging.application.port.out.MessagePublisher;
import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.port.out.dto.PublishResult;
import framey.messaging.domain.constant.OutboxStatus;
import framey.messaging.domain.model.OutboxEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static framey.messaging.domain.constant.OutboxConstants.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OutboxPublisherTest {

    private static final Duration PUBLISH_LEASE = Duration.ofSeconds(30);
    private static final Long OUTBOX_ID = 1L;
    private static final UUID EVENT_ID = UUID.randomUUID();
    private static final String ROUTING_KEY = "member.created";
    private static final String PAYLOAD = "{\"memberId\":1}";

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);

    private final MessagePublisher messagePublisher = mock(MessagePublisher.class);

    private final OutboxPublisher publisher = new OutboxPublisher(
            repository,
            messagePublisher,
            TransactionOperations.withoutTransaction(),
            PUBLISH_LEASE
    );

    private OutboxEvent event;

    @BeforeEach
    void setUp() {
        event = OutboxEvent.create(EVENT_ID, ROUTING_KEY, PAYLOAD, Instant.now());

        ReflectionTestUtils.setField(event, "id", OUTBOX_ID);
    }

    @Test
    @DisplayName("발행에 성공하면 PUBLISHED 상태로 변경한다")
    void publishesSuccessfully() {
        givenClaimableEvent();
        givenPublishResult(PublishResult.succeeded());

        publisher.publish(OUTBOX_ID);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isNotNull();
        assertThat(event.getRetryCount()).isZero();
        assertThat(event.getLastError()).isNull();

        verify(messagePublisher)
                .publish(EVENT_ID, ROUTING_KEY, PAYLOAD);
    }

    @Test
    @DisplayName("메시지를 발행하기 전에 이벤트를 선점한다")
    void claimsBeforePublishing() {
        givenClaimableEvent();

        final Instant before = Instant.now();

        when(messagePublisher.publish(EVENT_ID, ROUTING_KEY, PAYLOAD))
                .thenAnswer(invocation -> {
                    assertThat(event.getClaimToken()).isNotNull();

                    assertThat(event.getNextRetryAt())
                            .isBetween(
                                    before.plus(PUBLISH_LEASE),
                                    Instant.now().plus(PUBLISH_LEASE)
                            );

                    return PublishResult.succeeded();
                });

        publisher.publish(OUTBOX_ID);

        verify(messagePublisher)
                .publish(EVENT_ID, ROUTING_KEY, PAYLOAD);
    }

    @Test
    @DisplayName("이벤트 선점 시 발급한 토큰으로 발행 결과를 반영한다")
    void completesWithClaimToken() {
        givenClaimableEvent();

        final AtomicReference<UUID> claimToken = new AtomicReference<>();

        when(messagePublisher.publish(EVENT_ID, ROUTING_KEY, PAYLOAD))
                .thenAnswer(invocation -> {
                    claimToken.set(event.getClaimToken());

                    return PublishResult.succeeded();
                });

        publisher.publish(OUTBOX_ID);

        assertThat(claimToken.get()).isNotNull();

        verify(repository)
                .findClaimedByIdForUpdate(OUTBOX_ID, claimToken.get());
    }

    @Test
    @DisplayName("발행에 실패하면 재시도 횟수와 다음 재시도 시각을 기록한다")
    void recordsPublishFailure() {
        givenClaimableEvent();
        givenPublishResult(PublishResult.failed("broker nack"));

        final Instant before = Instant.now();

        publisher.publish(OUTBOX_ID);

        final Instant after = Instant.now();
        final var retryDelay = OutboxEvent.retryDelay(1);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("broker nack");
        assertThat(event.getPublishedAt()).isNull();

        assertThat(event.getNextRetryAt())
                .isBetween(
                        before.plus(retryDelay),
                        after.plus(retryDelay)
                );
    }

    @Test
    @DisplayName("발행 중 발생한 예외를 실패로 기록한다")
    void recordsUnexpectedException() {
        givenClaimableEvent();

        when(messagePublisher.publish(EVENT_ID, ROUTING_KEY, PAYLOAD))
                .thenThrow(new IllegalStateException("boom"));

        publisher.publish(OUTBOX_ID);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError())
                .contains("IllegalStateException", "boom");
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("최대 재시도 횟수에 도달하면 FAILED 상태로 변경한다")
    void failsWhenRetryLimitReached() {
        ReflectionTestUtils.setField(
                event,
                "retryCount",
                MAX_RETRY_COUNT - 1
        );

        givenClaimableEvent();
        givenPublishResult(PublishResult.failed("broker unavailable"));

        publisher.publish(OUTBOX_ID);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount())
                .isEqualTo(MAX_RETRY_COUNT);
        assertThat(event.getLastError()).isEqualTo("broker unavailable");
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("선점 가능한 이벤트가 없으면 발행하지 않는다")
    void skipsWhenNotClaimed() {
        when(repository.findDueByIdForUpdate(eq(OUTBOX_ID), any(Instant.class)))
                .thenReturn(Optional.empty());

        publisher.publish(OUTBOX_ID);

        verifyNoInteractions(messagePublisher);

        verify(repository, never())
                .findClaimedByIdForUpdate(any(), any());
    }

    @Test
    @DisplayName("선점 권한을 잃으면 이전 발행 결과를 반영하지 않는다")
    void skipsWhenClaimLost() {
        when(repository.findDueByIdForUpdate(eq(OUTBOX_ID), any(Instant.class)))
                .thenReturn(Optional.of(event));

        when(repository.findClaimedByIdForUpdate(eq(OUTBOX_ID), any(UUID.class)))
                .thenReturn(Optional.empty());

        givenPublishResult(PublishResult.failed("late failure"));

        publisher.publish(OUTBOX_ID);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isZero();
        assertThat(event.getLastError()).isNull();
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("트랜잭션의 null 반환은 선점 대상 없음과 구분하여 실패한다")
    void rejectsNullTransactionResult() {
        final TransactionOperations transaction = mock(TransactionOperations.class);
        final OutboxPublisher nullPublisher = new OutboxPublisher(
                repository,
                messagePublisher,
                transaction,
                PUBLISH_LEASE
        );

        assertThatThrownBy(() -> nullPublisher.publish(OUTBOX_ID))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("Outbox 선점 트랜잭션의 반환값은 null일 수 없습니다.");

        verifyNoInteractions(repository, messagePublisher);
    }

    private void givenClaimableEvent() {
        when(repository.findDueByIdForUpdate(eq(OUTBOX_ID), any(Instant.class)))
                .thenReturn(Optional.of(event));

        when(repository.findClaimedByIdForUpdate(eq(OUTBOX_ID), any(UUID.class)))
                .thenAnswer(invocation -> {
                    final UUID claimToken = invocation.getArgument(1);

                    return claimToken.equals(event.getClaimToken())
                            ? Optional.of(event)
                            : Optional.empty();
                });
    }

    private void givenPublishResult(final PublishResult result) {
        when(messagePublisher.publish(EVENT_ID, ROUTING_KEY, PAYLOAD))
                .thenReturn(result);
    }
}
