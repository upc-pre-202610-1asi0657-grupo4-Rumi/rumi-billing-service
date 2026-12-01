package com.rumi.billing.application;

import java.time.Instant;
import java.util.UUID;

/** Validated correction command translated from the platform HTTP request. */
public record PlatformSubscriptionCorrection(String reason, Instant expiresAt, Boolean cancel, Boolean confirm,
                                             UUID confirmTarget) {

    public boolean isCancellation() {
        return Boolean.TRUE.equals(cancel);
    }
}
