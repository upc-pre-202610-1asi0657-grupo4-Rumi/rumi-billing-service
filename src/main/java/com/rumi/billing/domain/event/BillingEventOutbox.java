package com.rumi.billing.domain.event;

/**
 * Transactional outbox of the Billing events (T10b, same pattern as rumi-iam-service). {@code add} must run in the
 * same transaction that changes the subscription: either both are stored or neither is. A relay publishes the stored
 * events afterwards to rumi.billing.events.
 */
public interface BillingEventOutbox {

    void add(SubscriptionChanged event);

    void add(PaymentRecorded event);
}
