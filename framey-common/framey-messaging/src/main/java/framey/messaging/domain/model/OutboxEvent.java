package framey.messaging.domain.model;

import framey.jpa.BaseAuditEntity;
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
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static framey.messaging.domain.constant.OutboxConstants.BASE_RETRY_DELAY;
import static framey.messaging.domain.constant.OutboxConstants.MAX_BACKOFF_EXPONENT;
import static framey.messaging.domain.constant.OutboxConstants.MAX_ERROR_LENGTH;
import static framey.messaging.domain.constant.OutboxConstants.MAX_RETRY_COUNT;
import static framey.messaging.domain.constant.OutboxConstants.MAX_RETRY_DELAY;

@Getter
@Entity
@Table(
        name = "outbox_event",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_outbox_event_event_id",
                        columnNames = {"event_id"}
                )
        },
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
public class OutboxEvent extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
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
            final UUID eventId,
            final String routingKey,
            final String payload,
            final Instant now
    ) {
        final OutboxEvent event = new OutboxEvent();

        event.eventId = eventId;
        event.routingKey = routingKey;
        event.payload = payload;
        event.nextRetryAt = now;
        event.status = OutboxStatus.PENDING;
        event.retryCount = 0;

        return event;
    }

    public boolean isPending() {
        return this.status == OutboxStatus.PENDING;
    }

    public boolean isFailed() {
        return this.status == OutboxStatus.FAILED;
    }

    public void claim(
            final UUID claimToken,
            final Instant leaseUntil
    ) {
        validatePending();

        this.claimToken = claimToken;
        this.nextRetryAt = leaseUntil;
    }

    public void markPublished(final Instant publishedAt) {
        validatePending();

        this.publishedAt = publishedAt;
        this.status = OutboxStatus.PUBLISHED;
        this.lastError = null;
        this.claimToken = null;
    }

    public void markFailed(
            final String error,
            final Instant now
    ) {
        validatePending();

        this.retryCount++;
        this.lastError = truncate(error);
        this.claimToken = null;

        if (this.retryCount >= MAX_RETRY_COUNT) {
            this.status = OutboxStatus.FAILED;
            return;
        }

        this.nextRetryAt = now.plus(retryDelay(this.retryCount));
    }

    public static Duration retryDelay(final int retryCount) {
        final int exponent = Math.clamp(
                retryCount - 1,
                0,
                MAX_BACKOFF_EXPONENT
        );

        final Duration delay =
                BASE_RETRY_DELAY.multipliedBy(1L << exponent);

        return delay.compareTo(MAX_RETRY_DELAY) > 0
                ? MAX_RETRY_DELAY
                : delay;
    }

    private void validatePending() {
        if (!isPending()) {
            throw new IllegalStateException(
                    "PENDING 상태의 이벤트만 처리할 수 있습니다. id="
                            + this.id + ", status=" + this.status
            );
        }
    }

    private static String truncate(final String value) {
        if (value == null || value.length() <= MAX_ERROR_LENGTH) {
            return value;
        }

        if (value.codePointCount(0, value.length()) <= MAX_ERROR_LENGTH) {
            return value;
        }

        return value.substring(
                0, value.offsetByCodePoints(0, MAX_ERROR_LENGTH)
        );
    }
}
