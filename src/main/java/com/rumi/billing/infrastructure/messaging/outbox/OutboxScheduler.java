package com.rumi.billing.infrastructure.messaging.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the relay and the cleanup on a schedule. Off with rumi.outbox.relay.enabled=false.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "rumi.outbox.relay.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxScheduler {

    private final OutboxRelay relay;
    private final OutboxCleanup cleanup;

    public OutboxScheduler(OutboxRelay relay, OutboxCleanup cleanup) {
        this.relay = relay;
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "${rumi.outbox.relay.interval:PT2S}")
    public void relayPendingEvents() {
        relay.relayBatch();
    }

    @Scheduled(cron = "${rumi.outbox.cleanup.cron:0 0 3 * * *}")
    public void deleteExpiredEvents() {
        cleanup.deleteExpiredEvents();
    }
}
