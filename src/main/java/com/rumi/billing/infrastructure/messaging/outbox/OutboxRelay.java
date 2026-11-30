package com.rumi.billing.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Publishes the pending outbox events (D3.9). Each run locks a batch with FOR UPDATE SKIP LOCKED, publishes every
 * event with publisher confirms and marks it as published, all in one transaction: a relay running in parallel
 * skips the locked rows, so no event is published twice by two relays. A failure is recorded on the event and
 * retried with exponential backoff; after the maximum number of attempts the event is marked as failed and logged.
 * Delivery is at least once (the broker may have the event if the commit fails), so consumers deduplicate by
 * eventId.
 */
@Component
public class OutboxRelay {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxRelay.class);

    private final SpringDataOutboxEventRepository repository;
    private final OutboxPublisher publisher;
    private final OutboxProperties.Relay settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public OutboxRelay(SpringDataOutboxEventRepository repository, OutboxPublisher publisher,
                       OutboxProperties properties, PlatformTransactionManager transactionManager, Clock clock) {
        this.repository = repository;
        this.publisher = publisher;
        this.settings = properties.relay();
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Publishes one batch of due events.
     *
     * @return the number of events published in this run
     */
    public int relayBatch() {
        Integer published = transaction.execute(status -> {
            Instant now = clock.instant();
            List<OutboxEventJpaEntity> due = repository.lockNextDue(now, settings.batchSize());
            int count = 0;
            for (OutboxEventJpaEntity event : due) {
                if (publish(event, now)) {
                    count++;
                }
            }
            return count;
        });
        return published == null ? 0 : published;
    }

    private boolean publish(OutboxEventJpaEntity event, Instant now) {
        try {
            publisher.publish(new OutboxMessage(event.getEventId(), event.getEventType(), event.getPayload()));
            event.markPublished(now);
            return true;
        } catch (RuntimeException exception) {
            String error = exception.getClass().getSimpleName() + ": " + exception.getMessage();
            boolean failed = event.recordFailure(error, now, settings.maxAttempts(),
                    settings.initialBackoff(), settings.maxBackoff());
            if (failed) {
                LOGGER.error("Outbox event {} {} failed after {} attempts and will not be retried: {}",
                        event.getEventType(), event.getEventId(), event.getAttempts(), error);
            } else {
                LOGGER.warn("Outbox event {} {} not published (attempt {}), next attempt at {}: {}",
                        event.getEventType(), event.getEventId(), event.getAttempts(), event.getNextAttemptAt(), error);
            }
            return false;
        }
    }
}
