package com.rumi.billing.infrastructure.messaging.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

/**
 * Settings of the outbox relay and of the cleanup of published events ({@code rumi.outbox.*}).
 */
@ConfigurationProperties(prefix = "rumi.outbox")
public record OutboxProperties(Relay relay, Cleanup cleanup) {

    public OutboxProperties {
        relay = Objects.requireNonNullElseGet(relay,
                () -> new Relay(true, null, 0, 0, null, null, null));
        cleanup = Objects.requireNonNullElseGet(cleanup, () -> new Cleanup(null, null));
    }

    /**
     * @param enabled        runs the scheduled relay and cleanup; tests turn it off and call them directly
     * @param interval       pause between two relay runs
     * @param batchSize      events locked and published per run
     * @param maxAttempts    attempts before an event is marked as failed
     * @param initialBackoff wait after the first failure; it doubles on each failure up to maxBackoff
     * @param publishTimeout how long to wait for the broker to confirm one event
     */
    public record Relay(boolean enabled, Duration interval, int batchSize, int maxAttempts,
                        Duration initialBackoff, Duration maxBackoff, Duration publishTimeout) {

        public Relay {
            interval = Objects.requireNonNullElse(interval, Duration.ofSeconds(2));
            batchSize = batchSize > 0 ? batchSize : 50;
            maxAttempts = maxAttempts > 0 ? maxAttempts : 10;
            initialBackoff = Objects.requireNonNullElse(initialBackoff, Duration.ofSeconds(5));
            maxBackoff = Objects.requireNonNullElse(maxBackoff, Duration.ofMinutes(10));
            publishTimeout = Objects.requireNonNullElse(publishTimeout, Duration.ofSeconds(5));
        }
    }

    /**
     * @param retention how long published and failed events are kept before the cleanup deletes them
     * @param cron      when the cleanup runs
     */
    public record Cleanup(Duration retention, String cron) {

        public Cleanup {
            retention = Objects.requireNonNullElse(retention, Duration.ofDays(7));
            cron = Objects.requireNonNullElse(cron, "0 0 3 * * *");
        }
    }
}
