package com.rumi.billing.application;

import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.domain.model.BuildingDirectoryEntry;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionSearchResult;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.repository.BuildingDirectoryRepository;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Platform read and correction use cases for Billing subscriptions (T10d). */
@Service
public class PlatformSubscriptionApplicationService {

    public static final int MAX_PAGE_SIZE = 100;

    private final SubscriptionRepository subscriptions;
    private final BuildingDirectoryRepository buildings;
    private final BillingEventOutbox events;
    private final Clock clock;

    public PlatformSubscriptionApplicationService(SubscriptionRepository subscriptions,
                                                  BuildingDirectoryRepository buildings,
                                                  BillingEventOutbox events, Clock clock) {
        this.subscriptions = subscriptions;
        this.buildings = buildings;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlatformSubscriptionPage list(PlatformActor actor, SubscriptionStatus status, UUID buildingId,
                                         int page, int size) {
        requirePlatformActor(actor);
        if (page < 0) {
            throw new IllegalArgumentException("page must be 0 or more");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        Instant now = Timestamps.now(clock);
        SubscriptionSearchResult result = subscriptions.findForPlatform(status, buildingId, now, page, size);
        Map<UUID, BuildingDirectoryEntry> directory = buildings.findAllByIds(result.items().stream()
                        .map(Subscription::getBuildingId).distinct().toList())
                .stream().collect(Collectors.toMap(BuildingDirectoryEntry::buildingId, Function.identity()));
        List<PlatformSubscriptionDetails> items = result.items().stream()
                .map(subscription -> details(subscription, now, directory.get(subscription.getBuildingId())))
                .toList();
        return new PlatformSubscriptionPage(items, page, size, result.totalItems());
    }

    @Transactional(readOnly = true)
    public PlatformSubscriptionDetails get(PlatformActor actor, UUID subscriptionId) {
        requirePlatformActor(actor);
        Subscription subscription = subscriptions.findById(subscriptionId)
                .orElseThrow(SubscriptionNotFoundException::new);
        Instant now = Timestamps.now(clock);
        return details(subscription, now, buildings.findById(subscription.getBuildingId()).orElse(null));
    }

    @Transactional
    public PlatformSubscriptionDetails correct(PlatformActor actor, UUID subscriptionId,
                                              PlatformSubscriptionCorrection request) {
        requirePlatformAdmin(actor);
        validate(request);
        if (request.isCancellation() && !subscriptionId.equals(request.confirmTarget())) {
            throw new IllegalArgumentException("confirmTarget must be the id of the subscription in the path");
        }

        Instant now = Timestamps.now(clock);
        Subscription subscription = subscriptions.findByIdForUpdate(subscriptionId)
                .orElseThrow(SubscriptionNotFoundException::new);
        Instant previousExpiresAt = subscription.getExpiresAt().orElse(null);
        String correction;
        try {
            if (request.expiresAt() != null) {
                subscription.extendExpiry(request.expiresAt().truncatedTo(ChronoUnit.SECONDS), now);
                correction = "EXPIRY_EXTENDED";
            } else {
                subscription.cancelByPlatform();
                correction = "CANCELLED";
            }
        } catch (IllegalStateException invalidState) {
            throw new SubscriptionCorrectionConflictException(invalidState.getMessage());
        }

        subscriptions.save(subscription);
        events.add(SubscriptionChanged.corrected(subscription, actor.userId(), correction, previousExpiresAt,
                request.reason(), now));
        return details(subscription, now, buildings.findById(subscription.getBuildingId()).orElse(null));
    }

    private static PlatformSubscriptionDetails details(Subscription subscription, Instant now,
                                                        BuildingDirectoryEntry building) {
        return new PlatformSubscriptionDetails(subscription, subscription.statusAt(now),
                building == null ? null : building.name(), building == null ? null : building.administratorId());
    }

    private static void requirePlatformActor(PlatformActor actor) {
        if (actor == null) {
            throw new IllegalArgumentException("A platform actor is required");
        }
    }

    private static void validate(PlatformSubscriptionCorrection request) {
        if (request.reason() == null || request.reason().isBlank() || request.reason().length() < 10
                || request.reason().length() > 500) {
            throw new IllegalArgumentException("reason must have between 10 and 500 characters");
        }
        if (request.expiresAt() != null) {
            if (request.cancel() != null || request.confirm() != null || request.confirmTarget() != null) {
                throw new IllegalArgumentException("Expiry extension does not accept cancellation confirmation fields");
            }
            return;
        }
        if (!request.isCancellation() || !Boolean.TRUE.equals(request.confirm()) || request.confirmTarget() == null) {
            throw new IllegalArgumentException("Cancellation requires cancel=true, confirm=true and confirmTarget");
        }
    }

    private static void requirePlatformAdmin(PlatformActor actor) {
        requirePlatformActor(actor);
        if (!actor.canCorrectSubscriptions()) {
            throw new PlatformAdminRequiredException();
        }
    }
}
