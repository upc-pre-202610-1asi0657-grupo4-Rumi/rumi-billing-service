package com.rumi.billing.infrastructure.messaging.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One integration event waiting in the outbox (D3.9). It is written in the transaction that changed the subscription
 * and published later by {@link OutboxRelay}. Pending: {@code publishedAt} and {@code failedAt} are both null.
 */
@Entity
@Table(name = "outbox_events")
public class OutboxEventJpaEntity {

    static final int MAX_ERROR_LENGTH = 1000;

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true)
    private UUID eventId;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false)
    private String payload;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "failed_at")
    private Instant failedAt;

    protected OutboxEventJpaEntity() {
    }

    OutboxEventJpaEntity(UUID eventId, UUID aggregateId, String eventType, String payload, Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.eventId = eventId;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.occurredAt = occurredAt;
        this.attempts = 0;
        this.nextAttemptAt = occurredAt;
    }

    void markPublished(Instant now) {
        this.attempts++;
        this.publishedAt = now;
        this.lastError = null;
    }

    /**
     * Records a failed attempt and schedules the next one with exponential backoff. After {@code maxAttempts}
     * the event is marked as failed and the relay no longer picks it.
     *
     * @return true if the event has just been marked as failed
     */
    boolean recordFailure(String error, Instant now, int maxAttempts, Duration initialBackoff, Duration maxBackoff) {
        this.attempts++;
        this.lastError = error == null ? null
                : error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
        if (attempts >= maxAttempts) {
            this.failedAt = now;
            return true;
        }
        Duration delay = initialBackoff.multipliedBy(1L << Math.min(attempts - 1, 30));
        this.nextAttemptAt = now.plus(delay.compareTo(maxBackoff) > 0 ? maxBackoff : delay);
        return false;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getFailedAt() {
        return failedAt;
    }
}
