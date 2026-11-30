package com.rumi.billing.infrastructure.messaging.outbox;

/**
 * Publishes one outbox event. Returns only when the broker has accepted it; any problem (broker down, no
 * confirmation, no queue bound) is an exception, and the relay retries the event later.
 */
public interface OutboxPublisher {

    void publish(OutboxMessage message);
}
