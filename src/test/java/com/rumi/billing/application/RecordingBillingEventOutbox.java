package com.rumi.billing.application;

import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.domain.event.PaymentRecorded;
import com.rumi.billing.domain.event.SubscriptionChanged;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the events added to the outbox, in order, so a test can check what each operation announces.
 */
class RecordingBillingEventOutbox implements BillingEventOutbox {

    final List<Object> events = new ArrayList<>();

    @Override
    public void add(SubscriptionChanged event) {
        events.add(event);
    }

    @Override
    public void add(PaymentRecorded event) {
        events.add(event);
    }

    <T> List<T> of(Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
