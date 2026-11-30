package com.rumi.billing.domain.event;

import com.rumi.billing.domain.model.Subscription;

import java.time.Instant;
import java.util.UUID;

/**
 * A subscription was chosen, activated or renewed by a payment, or stored as expired (T10b). IAM keeps whether the
 * owner is subscribed and Building the plan of each building; both compute "active" at read time from status and
 * expiresAt, since an active subscription that reaches its expiry is not stored as expired at once.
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
        Instant occurredAt
) {

    public static final String EVENT_TYPE = "SubscriptionChanged";

    public static SubscriptionChanged of(Subscription subscription, Instant occurredAt) {
        return new SubscriptionChanged(UUID.randomUUID(), subscription.getId(), subscription.getBuildingId(),
                subscription.getOwnerId(), subscription.getPlan().getCode(), subscription.getStatus().name(),
                subscription.getStartsAt().orElse(null), subscription.getExpiresAt().orElse(null), occurredAt);
    }
}
