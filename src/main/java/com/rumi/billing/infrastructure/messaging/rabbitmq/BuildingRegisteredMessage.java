package com.rumi.billing.infrastructure.messaging.rabbitmq;

import java.time.Instant;
import java.util.UUID;

/**
 * JSON published by rumi-building-service on rumi.building-management.events with routing key
 * building-management.building.registered. Billing needs the name (added in T10b). Unknown fields are ignored.
 */
public record BuildingRegisteredMessage(UUID eventId, UUID buildingId, UUID administratorId, String name,
                                        Instant occurredAt) {

    boolean isComplete() {
        return eventId != null && buildingId != null && administratorId != null && name != null && !name.isBlank()
                && occurredAt != null;
    }
}
