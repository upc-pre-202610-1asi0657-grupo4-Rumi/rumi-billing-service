package com.rumi.billing.application;

import java.util.List;

/** Paged platform subscription search result. */
public record PlatformSubscriptionPage(List<PlatformSubscriptionDetails> items, int page, int size,
                                       long totalItems) {

    public PlatformSubscriptionPage {
        items = List.copyOf(items);
    }

    public int totalPages() {
        return totalItems == 0 ? 0 : (int) Math.ceil((double) totalItems / size);
    }
}
