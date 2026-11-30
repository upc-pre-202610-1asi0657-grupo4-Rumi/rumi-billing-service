package com.rumi.billing.infrastructure.messaging.outbox;

import java.util.UUID;

/**
 * What the relay hands to the publisher: the JSON payload already contains the eventId.
 */
public record OutboxMessage(UUID eventId, String eventType, String payload) {
}
