package framey.messaging.domain.model;

import framey.messaging.domain.constant.OutboxStatus;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static framey.messaging.domain.constant.OutboxConstants.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxEventTest {

    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final UUID CLAIM_TOKEN = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final String ROUTING_KEY = "member.created";
    private static final String PAYLOAD = "{\"memberId\":1}";

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private static final Instant LEASE_UNTIL = NOW.plusSeconds(30);

    @Test
    @DisplayName("이벤트는 PENDING 상태로 생성된다")
    void createsPendingEvent() {
        final OutboxEvent event = newEvent();

        assertThat(event.getEventId()).isEqualTo(EVENT_ID);
        assertThat(event.getRoutingKey()).isEqualTo(ROUTING_KEY);
        assertThat(event.getPayload()).isEqualTo(PAYLOAD);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isZero();
        assertThat(event.getNextRetryAt()).isEqualTo(NOW);
        assertThat(event.getClaimToken()).isNull();
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getLastError()).isNull();
    }

    @Test
    @DisplayName("이벤트를 선점하면 토큰과 선점 만료 시각을 기록한다")
    void claimsEvent() {
        final OutboxEvent event = newEvent();

        event.claim(CLAIM_TOKEN, LEASE_UNTIL);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getClaimToken()).isEqualTo(CLAIM_TOKEN);
        assertThat(event.getNextRetryAt()).isEqualTo(LEASE_UNTIL);
        assertThat(event.getRetryCount()).isZero();
    }

    @Test
    @DisplayName("발행에 성공하면 PUBLISHED 상태로 변경한다")
    void marksPublished() {
        final OutboxEvent event = newEvent();
        event.claim(CLAIM_TOKEN, LEASE_UNTIL);

        event.markPublished(NOW);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isEqualTo(NOW);
        assertThat(event.getClaimToken()).isNull();
        assertThat(event.getLastError()).isNull();
    }

    @Test
    @DisplayName("발행에 실패하면 재시도 정보를 기록한다")
    void recordsFailure() {
        final OutboxEvent event = newEvent();
        event.claim(CLAIM_TOKEN, LEASE_UNTIL);

        event.markFailed("broker unavailable", NOW);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("broker unavailable");
        assertThat(event.getNextRetryAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(event.getClaimToken()).isNull();
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("최대 실패 횟수에 도달하면 FAILED 상태로 변경한다")
    void failsWhenRetryLimitReached() {
        final OutboxEvent event = newEvent();

        exhaustRetries(event);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount())
                .isEqualTo(MAX_RETRY_COUNT);

        assertThat(event.getClaimToken()).isNull();
        assertThat(event.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("발행 완료된 이벤트는 다시 처리할 수 없다")
    void rejectsPublishedEvent() {
        final OutboxEvent event = newEvent();
        event.markPublished(NOW);

        assertNotPending(event);
    }

    @Test
    @DisplayName("최종 실패한 이벤트는 다시 처리할 수 없다")
    void rejectsFailedEvent() {
        final OutboxEvent event = newEvent();
        exhaustRetries(event);

        assertNotPending(event);
    }

    @Test
    @DisplayName("실패 횟수에 따라 재시도 간격이 지수적으로 증가한다")
    void increasesRetryDelay() {
        assertThat(OutboxEvent.retryDelay(1))
                .isEqualTo(Duration.ofSeconds(5));

        assertThat(OutboxEvent.retryDelay(2))
                .isEqualTo(Duration.ofSeconds(10));

        assertThat(OutboxEvent.retryDelay(3))
                .isEqualTo(Duration.ofSeconds(20));

        assertThat(OutboxEvent.retryDelay(4))
                .isEqualTo(Duration.ofSeconds(40));
    }

    @Test
    @DisplayName("재시도 간격은 최대 지연 시간을 초과하지 않는다")
    void capsRetryDelay() {
        assertThat(OutboxEvent.retryDelay(MAX_RETRY_COUNT))
                .isEqualTo(MAX_RETRY_DELAY);

        assertThat(OutboxEvent.retryDelay(Integer.MAX_VALUE))
                .isEqualTo(MAX_RETRY_DELAY);
    }

    @Test
    @DisplayName("실패 메시지는 최대 500자까지 저장한다")
    void truncatesLongErrorMessage() {
        final OutboxEvent event = newEvent();

        event.markFailed("a".repeat(600), NOW);

        assertThat(event.getLastError())
                .isEqualTo("a".repeat(500));
    }

    private OutboxEvent newEvent() {
        return OutboxEvent.create(
                EVENT_ID,
                ROUTING_KEY,
                PAYLOAD,
                NOW
        );
    }

    private void exhaustRetries(final OutboxEvent event) {
        for (int i = 0; i < MAX_RETRY_COUNT; i++) {
            event.markFailed("broker unavailable", event.getNextRetryAt());
        }
    }

    private void assertNotPending(final OutboxEvent event) {
        assertThatThrownBy(() -> event.claim(CLAIM_TOKEN, LEASE_UNTIL))
                .isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> event.markPublished(NOW))
                .isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> event.markFailed("error", NOW))
                .isInstanceOf(IllegalStateException.class);
    }
}
