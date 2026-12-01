package com.rumi.billing.domain.event;

import com.rumi.billing.domain.model.Subscription;

import java.time.Instant;
import java.util.UUID;

/**
 * A subscription changed through a building action, payment or platform correction (T10b). IAM keeps the owner's
 * subscription and audit timeline, and Building keeps the building's plan. Platform corrections include actor and
 * reason metadata so downstream projections can record the administrative action in the same event.
 *
 * @param startsAt  null while the subscription waits for its first payment
 * @param expiresAt null while the subscription waits for its first payment
 */
public record SubscriptionChanged(
        UUID eventId,
        UUID subscriptionId,
        UUID buildingId,
        UUID ownerId,
        String planCode,
        String status,
        Instant startsAt,
        Instant expiresAt,
        Instant occurredAt,
        UUID actorId,
        String actorRole,
        String correction,
        Instant previousExpiresAt,
        String reason
) {

    public static final String EVENT_TYPE = "SubscriptionChanged";

    /** Source-compatible constructor for ordinary subscription changes. */
    public SubscriptionChanged(UUID eventId, UUID subscriptionId, UUID buildingId, UUID ownerId, String planCode,
                               String status, Instant startsAt, Instant expiresAt, Instant occurredAt) {
        this(eventId, subscriptionId, buildingId, ownerId, planCode, status, startsAt, expiresAt, occurredAt,
                null, null, null, null, null);
    }

    public static SubscriptionChanged of(Subscription subscription, Instant occurredAt) {
        return new SubscriptionChanged(UUID.randomUUID(), subscription.getId(), subscription.getBuildingId(),
                subscription.getOwnerId(), subscription.getPlan().getCode(), subscription.getStatus().name(),
                subscription.getStartsAt().orElse(null), subscription.getExpiresAt().orElse(null), occurredAt);
    }

    public static SubscriptionChanged corrected(Subscription subscription, UUID actorId, String correction,
                                                Instant previousExpiresAt, String reason, Instant occurredAt) {
        return new SubscriptionChanged(UUID.randomUUID(), subscription.getId(), subscription.getBuildingId(),
                subscription.getOwnerId(), subscription.getPlan().getCode(), subscription.getStatus().name(),
                subscription.getStartsAt().orElse(null), subscription.getExpiresAt().orElse(null), occurredAt,
                actorId, "PLATFORM_ADMIN", correction, previousExpiresAt, reason);
    }
}
