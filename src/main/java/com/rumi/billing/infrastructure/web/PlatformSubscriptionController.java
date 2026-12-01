package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.PlatformActor;
import com.rumi.billing.application.PlatformSubscriptionApplicationService;
import com.rumi.billing.application.PlatformSubscriptionCorrection;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.infrastructure.web.dto.PlatformSubscriptionCorrectionRequest;
import com.rumi.billing.infrastructure.web.dto.PlatformSubscriptionPageResponse;
import com.rumi.billing.infrastructure.web.dto.PlatformSubscriptionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Platform subscription search and audited corrections (T10d). */
@RestController
@RequestMapping("/api/v1/platform/subscriptions")
@Tag(name = "Platform subscriptions", description = "Platform subscription directory and audited corrections (T10d)")
@Validated
public class PlatformSubscriptionController {

    private final PlatformSubscriptionApplicationService service;

    public PlatformSubscriptionController(PlatformSubscriptionApplicationService service) {
        this.service = service;
    }

    @Operation(summary = "List platform subscriptions",
            description = "Filter by current status and/or building. Results are newest first, paged, and include "
                    + "the building name from Billing's local directory.")
    @ApiResponse(responseCode = "200", description = "The matching subscriptions")
    @PlatformGatewayHeaders
    @GetMapping
    public PlatformSubscriptionPageResponse list(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @RequestParam(required = false) SubscriptionStatus status,
            @RequestParam(required = false) UUID buildingId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PlatformSubscriptionApplicationService.MAX_PAGE_SIZE)
            int size
    ) {
        return PlatformSubscriptionPageResponse.from(service.list(actor, status, buildingId, page, size));
    }

    @Operation(summary = "Read a platform subscription",
            description = "Returns the subscription, owner and local building directory details.")
    @ApiResponse(responseCode = "404", description = "The subscription does not exist")
    @PlatformGatewayHeaders
    @GetMapping("/{subscriptionId}")
    public PlatformSubscriptionResponse get(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @PathVariable UUID subscriptionId
    ) {
        return PlatformSubscriptionResponse.from(service.get(actor, subscriptionId));
    }

    @Operation(summary = "Correct a platform subscription",
            description = "Extends an active expiry with a reason, or cancels a pending/active subscription with "
                    + "reason, confirm=true and confirmTarget equal to the path id. Billing publishes the state and "
                    + "actor metadata through its transactional outbox for IAM and Building projections.")
    @ApiResponse(responseCode = "400", description = "Invalid correction, reason, or confirmation target")
    @ApiResponse(responseCode = "403", description = "Only PLATFORM_ADMIN can correct subscriptions")
    @ApiResponse(responseCode = "404", description = "The subscription does not exist")
    @ApiResponse(responseCode = "409", description = "The subscription cannot be corrected in its current state")
    @PlatformGatewayHeaders
    @PatchMapping("/{subscriptionId}")
    public PlatformSubscriptionResponse correct(
            @Parameter(hidden = true) @CurrentPlatformActor PlatformActor actor,
            @PathVariable UUID subscriptionId,
            @Valid @RequestBody PlatformSubscriptionCorrectionRequest request
    ) {
        PlatformSubscriptionCorrection correction = new PlatformSubscriptionCorrection(request.reason(),
                request.expiresAt(), request.cancel(), request.confirm(), request.confirmTarget());
        return PlatformSubscriptionResponse.from(service.correct(actor, subscriptionId, correction));
    }
}
