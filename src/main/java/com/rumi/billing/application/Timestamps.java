package com.rumi.billing.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * The current instant as Billing uses and stores it: truncated to seconds, the convention of the other services.
 * Instant.now() has nanoseconds on Linux and PostgreSQL keeps microseconds (rounded), so an instant that was not
 * truncated would come back from the database different from the one Billing computed and answered. Every instant
 * that Billing persists (startsAt, expiresAt and createdAt of subscriptions, payments and checkouts) derives from this
 * one, so none of them has a fraction of a second.
 */
final class Timestamps {

    private Timestamps() {
    }

    static Instant now(Clock clock) {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
