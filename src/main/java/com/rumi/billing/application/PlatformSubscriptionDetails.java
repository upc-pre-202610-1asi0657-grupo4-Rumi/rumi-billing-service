package com.rumi.billing.application;

import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;

import java.util.UUID;

/** Subscription details enriched by Billing's local directory of buildings. */
public record PlatformSubscriptionDetails(Subscription subscription, SubscriptionStatus status,
                                          String buildingName, UUID buildingAdministratorId) {
}
