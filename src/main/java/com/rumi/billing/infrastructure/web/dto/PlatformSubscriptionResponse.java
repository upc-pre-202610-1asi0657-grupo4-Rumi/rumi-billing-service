package com.rumi.billing.infrastructure.web.dto;

import com.rumi.billing.application.PlatformSubscriptionDetails;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(name = "PlatformSubscriptionResponse", description = "A subscription and its local building directory details")
public record PlatformSubscriptionResponse(
        UUID id,
        UUID ownerId,
        UUID buildingId,
        String buildingName,
        UUID buildingAdministratorId,
        PlanResponse plan,
        SubscriptionStatus status,
        Instant startsAt,
        Instant expiresAt,
        Instant createdAt
) {

    public static PlatformSubscriptionResponse from(PlatformSubscriptionDetails details) {
        Subscription subscription = details.subscription();
        return new PlatformSubscriptionResponse(subscription.getId(), subscription.getOwnerId(),
                subscription.getBuildingId(), details.buildingName(), details.buildingAdministratorId(),
                PlanResponse.from(subscription.getPlan()), details.status(), subscription.getStartsAt().orElse(null),
                subscription.getExpiresAt().orElse(null), subscription.getCreatedAt());
    }
}
