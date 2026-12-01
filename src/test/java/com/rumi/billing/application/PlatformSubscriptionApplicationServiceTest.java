package com.rumi.billing.application;

import com.rumi.billing.MutableClock;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.domain.model.BillingFixtures;
import com.rumi.billing.domain.model.BuildingDirectoryEntry;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.repository.BuildingDirectoryRepository;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.rumi.billing.domain.model.BillingFixtures.BUILDING_ID;
import static com.rumi.billing.domain.model.BillingFixtures.MONTHLY;
import static com.rumi.billing.domain.model.BillingFixtures.NOW;
import static com.rumi.billing.domain.model.BillingFixtures.OWNER_ID;
import static com.rumi.billing.domain.model.BillingFixtures.approvedPayment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformSubscriptionApplicationServiceTest {

    private static final UUID OTHER_BUILDING_ID = UUID.randomUUID();
    private static final UUID PLATFORM_ADMIN_ID = UUID.randomUUID();
    private static final PlatformActor PLATFORM_ADMIN = new PlatformActor(PLATFORM_ADMIN_ID, PlatformRole.PLATFORM_ADMIN);
    private static final PlatformActor PLATFORM_SUPPORT = new PlatformActor(UUID.randomUUID(),
            PlatformRole.PLATFORM_SUPPORT);

    private final InMemorySubscriptionRepository subscriptions = new InMemorySubscriptionRepository();
    private final InMemoryBuildings buildings = new InMemoryBuildings();
    private final RecordingBillingEventOutbox outbox = new RecordingBillingEventOutbox();
    private final MutableClock clock = new MutableClock(NOW);
    private final PlatformSubscriptionApplicationService service = new PlatformSubscriptionApplicationService(
            subscriptions, buildings, outbox, clock);

    @Test
    void listsAndFiltersCurrentStatusAndBuildingWithDirectoryDetails() {
        Subscription active = active(BUILDING_ID);
        subscriptions.save(active);
        subscriptions.save(Subscription.choose(UUID.randomUUID(), OWNER_ID, OTHER_BUILDING_ID, MONTHLY, NOW));
        buildings.save(new BuildingDirectoryEntry(BUILDING_ID, "Torre Central", UUID.randomUUID(), NOW));

        PlatformSubscriptionPage page = service.list(PLATFORM_SUPPORT, SubscriptionStatus.ACTIVE, BUILDING_ID, 0, 20);

        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.subscription().getId()).isEqualTo(active.getId());
            assertThat(item.status()).isEqualTo(SubscriptionStatus.ACTIVE);
            assertThat(item.buildingName()).isEqualTo("Torre Central");
        });
        assertThat(page.totalItems()).isEqualTo(1);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    @Test
    void extendingAnExpiryRequiresPlatformAdminAndPublishesAuditMetadataInTheStateEvent() {
        Subscription subscription = active(BUILDING_ID);
        subscriptions.save(subscription);
        Instant previousExpiry = subscription.getExpiresAt().orElseThrow();
        Instant extendedExpiry = previousExpiry.plus(Duration.ofDays(30)).plusNanos(987_654_321);
        PlatformSubscriptionCorrection correction = new PlatformSubscriptionCorrection(
                "Approved support ticket 1240", extendedExpiry, null, null, null);

        PlatformSubscriptionDetails updated = service.correct(PLATFORM_ADMIN, subscription.getId(), correction);

        Instant storedExpiry = extendedExpiry.truncatedTo(ChronoUnit.SECONDS);
        assertThat(updated.subscription().getExpiresAt()).contains(storedExpiry);
        SubscriptionChanged event = outbox.of(SubscriptionChanged.class).getFirst();
        assertThat(event.actorId()).isEqualTo(PLATFORM_ADMIN_ID);
        assertThat(event.actorRole()).isEqualTo("PLATFORM_ADMIN");
        assertThat(event.correction()).isEqualTo("EXPIRY_EXTENDED");
        assertThat(event.previousExpiresAt()).isEqualTo(previousExpiry);
        assertThat(event.reason()).isEqualTo("Approved support ticket 1240");

        assertThatThrownBy(() -> service.correct(PLATFORM_SUPPORT, subscription.getId(), correction))
                .isInstanceOf(PlatformAdminRequiredException.class);
    }

    @Test
    void cancellationRequiresMatchingConfirmationAndPublishesAnAuditedStateChange() {
        Subscription subscription = active(BUILDING_ID);
        subscriptions.save(subscription);
        PlatformSubscriptionCorrection correction = new PlatformSubscriptionCorrection(
                "Approved support ticket 1241", null, true, true, subscription.getId());

        PlatformSubscriptionDetails updated = service.correct(PLATFORM_ADMIN, subscription.getId(), correction);

        assertThat(updated.status()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(outbox.of(SubscriptionChanged.class)).singleElement()
                .satisfies(event -> {
                    assertThat(event.correction()).isEqualTo("CANCELLED");
                    assertThat(event.actorId()).isEqualTo(PLATFORM_ADMIN_ID);
                });
    }

    @Test
    void rejectsAConfirmationForAnotherSubscription() {
        Subscription subscription = active(BUILDING_ID);
        subscriptions.save(subscription);
        PlatformSubscriptionCorrection correction = new PlatformSubscriptionCorrection(
                "Approved support ticket 1242", null, true, true, UUID.randomUUID());

        assertThatThrownBy(() -> service.correct(PLATFORM_ADMIN, subscription.getId(), correction))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("confirmTarget must be the id of the subscription in the path");
        assertThat(outbox.events).isEmpty();
    }

    private static Subscription active(UUID buildingId) {
        Subscription subscription = Subscription.choose(UUID.randomUUID(), OWNER_ID, buildingId, MONTHLY, NOW);
        subscription.registerApprovedPayment(approvedPayment(subscription, NOW), NOW);
        return subscription;
    }

    private static final class InMemoryBuildings implements BuildingDirectoryRepository {

        private final Map<UUID, BuildingDirectoryEntry> entries = new HashMap<>();

        @Override
        public Optional<BuildingDirectoryEntry> findById(UUID buildingId) {
            return Optional.ofNullable(entries.get(buildingId));
        }

        @Override
        public List<BuildingDirectoryEntry> findAllByIds(java.util.Collection<UUID> buildingIds) {
            return buildingIds.stream().map(entries::get).filter(entry -> entry != null).toList();
        }

        @Override
        public void save(BuildingDirectoryEntry entry) {
            entries.put(entry.buildingId(), entry);
        }
    }
}
