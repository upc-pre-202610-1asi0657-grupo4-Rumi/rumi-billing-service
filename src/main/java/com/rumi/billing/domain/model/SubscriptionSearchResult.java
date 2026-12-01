package com.rumi.billing.domain.model;

import java.util.List;

/** One page of platform subscription results and the total number matching the filters. */
public record SubscriptionSearchResult(List<Subscription> items, long totalItems) {

    public SubscriptionSearchResult {
        items = List.copyOf(items);
        if (totalItems < 0) {
            throw new IllegalArgumentException("totalItems cannot be negative");
        }
    }
}
