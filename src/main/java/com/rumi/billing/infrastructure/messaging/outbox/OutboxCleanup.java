package com.rumi.billing.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Deletes the events published, or marked as failed, longer ago than the retention (as in rumi-iam-service). The
 * relay logs a failed event (type and eventId) when it gives up.
 */
@Component
public class OutboxCleanup {

    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxCleanup.class);

    private final SpringDataOutboxEventRepository repository;
    private final OutboxProperties.Cleanup settings;
    private final Clock clock;

    public OutboxCleanup(SpringDataOutboxEventRepository repository, OutboxProperties properties, Clock clock) {
        this.repository = repository;
        this.settings = properties.cleanup();
        this.clock = clock;
    }

    @Transactional
    public int deleteExpiredEvents() {
        Instant before = clock.instant().minus(settings.retention());
        int published = repository.deletePublishedBefore(before);
        int failed = repository.deleteFailedBefore(before);
        if (published + failed > 0) {
            LOGGER.info("Deleted {} published and {} failed outbox events older than {}",
                    published, failed, settings.retention());
        }
        return published + failed;
    }
}
