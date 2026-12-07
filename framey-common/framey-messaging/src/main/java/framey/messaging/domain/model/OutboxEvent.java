package framey.messaging.domain.model;

import framey.jpa.BaseEntity;
import framey.messaging.domain.constant.OutboxStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(
        name = "outbox_event",
        indexes = {
                @Index(
                        name = "idx_outbox_event_status_next_retry",
                        columnList = "status, next_retry_at, id"
                ),
                @Index(
                        name = "idx_outbox_event_status_published_at",
                        columnList = "status, published_at"
                )
        }
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent extends BaseEntity {

    public static final int MAX_RETRY_COUNT = 20;
    public static final Duration BASE_RETRY_DELAY = Duration.ofSeconds(5);
    public static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);
    private static final int MAX_BACKOFF_EXPONENT = 6;
    private static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, unique = true)
    private UUID eventId;

    @Column(nullable = false, updatable = false, length = 200)
    private String routingKey;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OutboxStatus status;

    @Column(nullable = false)
    private int retryCount;

    @Column(length = MAX_ERROR_LENGTH)
    private String lastError;

    private Instant publishedAt;

    @Column(nullable = false)
    private Instant nextRetryAt;

    private UUID claimToken;

    public static OutboxEvent create(
            UUID eventId,
            String routingKey,
            String payload
    ) {
        return create(eventId, routingKey, payload, Instant.now());
    }

    public static OutboxEvent create(
            UUID eventId,
            String routingKey,
            String payload,
            Instant now
    ) {
        OutboxEvent event = new OutboxEvent();
        event.eventId = Objects.requireNonNull(eventId);
        event.routingKey = Objects.requireNonNull(routingKey);
        event.payload = Objects.requireNonNull(payload);
        event.status = OutboxStatus.PENDING;
        event.retryCount = 0;
        event.nextRetryAt = Objects.requireNonNull(now);

        return event;
    }

    public boolean isPending() {
        return this.status == OutboxStatus.PENDING;
    }

    public boolean isFailed() {
        return this.status == OutboxStatus.FAILED;
    }

    public void claim(UUID claimToken, Instant leaseUntil) {
        validatePending();

        this.claimToken = Objects.requireNonNull(claimToken);
        this.nextRetryAt = Objects.requireNonNull(leaseUntil);
    }

    public void markPublished(Instant publishedAt) {
        validatePending();

        this.publishedAt = Objects.requireNonNull(publishedAt);
        this.status = OutboxStatus.PUBLISHED;
        this.lastError = null;
        this.claimToken = null;
    }

    public void markFailed(String error, Instant now) {
        validatePending();

        this.retryCount++;
        this.lastError = truncate(error);
        this.claimToken = null;

        if (this.retryCount >= MAX_RETRY_COUNT) {
            this.status = OutboxStatus.FAILED;
            return;
        }

        this.nextRetryAt = Objects.requireNonNull(now).plus(retryDelay(this.retryCount));
    }

    public static Duration retryDelay(int retryCount) {
        int exponent = Math.min(Math.max(retryCount - 1, 0), MAX_BACKOFF_EXPONENT);
        Duration delay = BASE_RETRY_DELAY.multipliedBy(1L << exponent);

        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }

    private void validatePending() {
        if (!isPending()) {
            throw new IllegalStateException(
                    "PENDING 상태의 이벤트만 처리할 수 있습니다. id=" + this.id + ", status=" + this.status
            );
        }
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }

        return value.substring(0, MAX_ERROR_LENGTH);
    }
}
