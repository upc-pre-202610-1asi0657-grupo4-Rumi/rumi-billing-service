package com.rumi.billing.application;

import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.MutableClock;
import com.rumi.billing.domain.model.BillingFixtures;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.Plan;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.rumi.billing.domain.model.BillingFixtures.MONTHLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Plans, subscriptions and their history. Paying is CheckoutApplicationService (CheckoutApplicationServiceTest);
 * here an approved payment is registered on the aggregate directly.
 */
class BillingApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-31T15:00:00Z");
    private static final UUID OWNER_ID = UUID.fromString("7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f");
    private static final UUID BUILDING_ID = UUID.fromString("3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b");
    private static final AdministratorContext ADMINISTRATOR = new AdministratorContext(OWNER_ID, Set.of(BUILDING_ID));

    private final InMemorySubscriptionRepository subscriptions = new InMemorySubscriptionRepository();
    private final MutableClock clock = new MutableClock(NOW);
    private final RecordingBillingEventOutbox outbox = new RecordingBillingEventOutbox();
    private BillingApplicationService service;

    @BeforeEach
    void createTheService() {
        service = new BillingApplicationService(new InMemoryPlanRepository(), subscriptions, outbox, clock);
    }

    @Test
    void listsThePlansCheapestFirst() {
        assertThat(service.listPlans()).extracting(Plan::getCode).containsExactly("MONTHLY", "ANNUAL");
    }

    @Test
    void choosingAPlanStoresASubscriptionPendingPayment() {
        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");

        Subscription stored = subscriptions.stored(subscription.getId());
        assertThat(stored.getOwnerId()).isEqualTo(OWNER_ID);
        assertThat(stored.getBuildingId()).isEqualTo(BUILDING_ID);
        assertThat(stored.getPlan()).isEqualTo(MONTHLY);
        assertThat(stored.getStatus()).isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThat(stored.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void theStoredInstantsHaveNoFractionOfASecond() {
        clock.setInstant(Instant.parse("2026-01-31T15:00:00.122094500Z"));

        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");

        assertThat(subscriptions.stored(subscription.getId()).getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void aBuildingThatIsNotInTheTokenOfTheAdministratorCannotChooseAPlan() {
        AdministratorContext ofAnotherBuilding = new AdministratorContext(OWNER_ID, Set.of(UUID.randomUUID()));

        assertThatThrownBy(() -> service.chooseSubscription(ofAnotherBuilding, BUILDING_ID, "MONTHLY"))
                .isInstanceOf(BuildingAccessDeniedException.class)
                .hasMessage(BuildingAccessDeniedException.MESSAGE);
        assertThat(subscriptions.findOpenByBuildingIdForUpdate(BUILDING_ID)).isEmpty();
    }

    @Test
    void anUnknownPlanIsNotFound() {
        assertThatThrownBy(() -> service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "WEEKLY"))
                .isInstanceOf(PlanNotFoundException.class)
                .hasMessage(PlanNotFoundException.MESSAGE);
    }

    @Test
    void aBuildingWithASubscriptionPendingPaymentCannotChooseAgain() {
        service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");

        assertThatThrownBy(() -> service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "ANNUAL"))
                .isInstanceOf(BuildingAlreadySubscribedException.class)
                .hasMessage(BuildingAlreadySubscribedException.MESSAGE);
    }

    @Test
    void aBuildingWithACurrentActiveSubscriptionCannotChooseAgain() {
        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        pay(subscription.getId());
        clock.advance(Duration.ofDays(27));

        assertThatThrownBy(() -> service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "ANNUAL"))
                .isInstanceOf(BuildingAlreadySubscribedException.class);
    }

    @Test
    void choosingAPlanForABuildingWhoseSubscriptionHasExpiredStoresItAsExpiredAndCreatesANewOne() {
        Subscription first = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        pay(first.getId());
        clock.setInstant(Instant.parse("2026-02-28T15:00:00Z"));

        Subscription second = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "ANNUAL");

        assertThat(subscriptions.stored(first.getId()).getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(subscriptions.stored(second.getId()).getStatus()).isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThat(second.getPlan().getCode()).isEqualTo("ANNUAL");
        assertThat(outbox.of(SubscriptionChanged.class))
                .extracting(event -> event.subscriptionId() + " " + event.status())
                .containsExactly(first.getId() + " PENDING_PAYMENT", first.getId() + " EXPIRED",
                        second.getId() + " PENDING_PAYMENT");
    }

    @Test
    void choosingAPlanAnnouncesTheNewSubscriptionWithoutPersonalData() {
        Subscription chosen = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");

        assertThat(outbox.events).singleElement().isInstanceOfSatisfying(SubscriptionChanged.class, event -> {
            assertThat(event.subscriptionId()).isEqualTo(chosen.getId());
            assertThat(event.buildingId()).isEqualTo(BUILDING_ID);
            assertThat(event.ownerId()).isEqualTo(OWNER_ID);
            assertThat(event.planCode()).isEqualTo("MONTHLY");
            assertThat(event.status()).isEqualTo("PENDING_PAYMENT");
            assertThat(event.startsAt()).isNull();
            assertThat(event.expiresAt()).isNull();
            assertThat(event.occurredAt()).isEqualTo(NOW);
        });
    }

    @Test
    void aRefusedChoiceAnnouncesNothing() {
        service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        outbox.events.clear();

        assertThatThrownBy(() -> service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "ANNUAL"))
                .isInstanceOf(BuildingAlreadySubscribedException.class);
        assertThat(outbox.events).isEmpty();
    }

    @Test
    void listsTheSubscriptionsOfABuildingNewestFirstWithTheirStatusAsOfNow() {
        Subscription first = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        pay(first.getId());
        clock.setInstant(Instant.parse("2026-02-28T15:00:00Z"));
        Subscription second = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "ANNUAL");
        AdministratorContext anotherAdministrator = new AdministratorContext(UUID.randomUUID(), Set.of(BUILDING_ID));

        List<SubscriptionDetails> listed = service.listSubscriptions(anotherAdministrator, BUILDING_ID);

        assertThat(listed).extracting(details -> details.subscription().getId())
                .containsExactly(second.getId(), first.getId());
        assertThat(listed).extracting(SubscriptionDetails::status)
                .containsExactly(SubscriptionStatus.PENDING_PAYMENT, SubscriptionStatus.EXPIRED);
    }

    @Test
    void aBuildingThatIsNotInTheTokenIsRefusedAndOneWithoutPlansIsEmpty() {
        service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        UUID otherBuilding = UUID.randomUUID();

        assertThatThrownBy(() -> service.listSubscriptions(
                new AdministratorContext(OWNER_ID, Set.of(otherBuilding)), BUILDING_ID))
                .isInstanceOf(BuildingAccessDeniedException.class);
        assertThat(service.listSubscriptions(new AdministratorContext(OWNER_ID, Set.of(otherBuilding)),
                otherBuilding)).isEmpty();
    }

    @Test
    void readsTheSubscriptionOfItsOwnerOnly() {
        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");

        assertThat(service.getSubscription(OWNER_ID, subscription.getId()).status())
                .isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThatThrownBy(() -> service.getSubscription(UUID.randomUUID(), subscription.getId()))
                .isInstanceOf(SubscriptionNotFoundException.class)
                .hasMessage(SubscriptionNotFoundException.MESSAGE);
        assertThatThrownBy(() -> service.getSubscription(OWNER_ID, UUID.randomUUID()))
                .isInstanceOf(SubscriptionNotFoundException.class);
    }

    @Test
    void reportsAnActiveSubscriptionPastItsExpiryAsExpiredWithoutStoringIt() {
        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        pay(subscription.getId());
        clock.setInstant(Instant.parse("2026-03-01T00:00:00Z"));

        SubscriptionDetails details = service.getSubscription(OWNER_ID, subscription.getId());

        assertThat(details.status()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(subscriptions.stored(subscription.getId()).getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    void listsThePaymentsNewestFirstForTheOwnerOnly() {
        Subscription subscription = service.chooseSubscription(ADMINISTRATOR, BUILDING_ID, "MONTHLY");
        pay(subscription.getId());
        clock.advance(Duration.ofDays(1));
        pay(subscription.getId());

        List<Payment> payments = service.listPayments(OWNER_ID, subscription.getId());

        assertThat(payments).extracting(Payment::getCreatedAt).containsExactly(NOW.plus(Duration.ofDays(1)), NOW);
        assertThatThrownBy(() -> service.listPayments(UUID.randomUUID(), subscription.getId()))
                .isInstanceOf(SubscriptionNotFoundException.class);
    }

    private void pay(UUID subscriptionId) {
        Subscription subscription = subscriptions.stored(subscriptionId);
        subscription.registerApprovedPayment(BillingFixtures.approvedPayment(subscription, clock.instant()),
                clock.instant());
        subscriptions.save(subscription);
    }
}
