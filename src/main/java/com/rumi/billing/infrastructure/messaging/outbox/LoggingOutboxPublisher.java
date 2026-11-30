package com.rumi.billing.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Fake publisher for the dev profile (rumi.messaging.enabled=false): logs the event instead of sending it.
 */
@Component
@ConditionalOnProperty(name = "rumi.messaging.enabled", havingValue = "false")
public class LoggingOutboxPublisher implements OutboxPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggingOutboxPublisher.class);

    @Override
    public void publish(OutboxMessage message) {
        LOGGER.info("Messaging disabled: {} {} not sent to RabbitMQ", message.eventType(), message.eventId());
    }
}
