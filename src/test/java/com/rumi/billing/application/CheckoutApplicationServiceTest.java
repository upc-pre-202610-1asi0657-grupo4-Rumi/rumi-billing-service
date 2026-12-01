package com.rumi.billing.application;

import com.rumi.billing.domain.event.PaymentRecorded;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.MutableClock;
import com.rumi.billing.domain.model.Checkout;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.PaymentStatus;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.PaymentGateway;
import com.rumi.billing.domain.service.ProviderPayment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.rumi.billing.domain.model.BillingFixtures.MONTHLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CheckoutApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-31T15:00:00Z");
    private static final UUID BUILDING_ID = UUID.fromString("3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b");
    private static final AdministratorContext ADMINISTRATOR =
            new AdministratorContext(UUID.randomUUID(), Set.of(BUILDING_ID));
    private static final AdministratorContext OTHER_ADMINISTRATOR =
            new AdministratorContext(UUID.randomUUID(), Set.of(UUID.randomUUID()));

    private final InMemorySubscriptionRepository subscriptions = new InMemorySubscriptionRepository();
    private final InMemoryCheckoutRepository checkouts = new InMemoryCheckoutRepository();
    private final ScriptedGateway gateway = new ScriptedGateway();
    private final MutableClock clock = new MutableClock(NOW);
    private final RecordingBillingEventOutbox outbox = new RecordingBillingEventOutbox();
    private final CheckoutApplicationService service = new CheckoutApplicationService(subscriptions, checkouts,
            gateway, outbox, clock, new TransactionTemplate(new NoOpTransactionManager()), "http://localhost:4200",
            Duration.ofMinutes(30));

    private Subscription subscription;

    @BeforeEach
    void aSubscriptionPendingPayment() {
        subscription = subscriptions.save(Subscription.choose(UUID.randomUUID(), ADMINISTRATOR.userId(), BUILDING_ID,
                MONTHLY, NOW));
    }

    @Test
    void createsTheCheckoutWithThePriceOfThePlanAndTheReturnUrlOfTheBuilding() {
        CheckoutResult result = service.createCheckout(ADMINISTRATOR, subscription.getId());

        assertThat(result.created()).isTrue();
        CheckoutRequest request = gateway.requests.getFirst();
        assertThat(request.checkoutId()).isEqualTo(result.checkout().getId());
        assertThat(request.amount()).isEqualTo(new Money(new BigDecimal("199.00"), "PEN"));
        assertThat(request.itemCode()).isEqualTo("MONTHLY");
        assertThat(request.itemTitle()).isEqualTo("Rumi · Plan mensual");
        assertThat(request.returnUrl()).isEqualTo("http://localhost:4200/building/" + BUILDING_ID + "/billing/result");
        assertThat(request.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        Checkout stored = checkouts.findById(result.checkout().getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(Checkout.Status.OPEN);
        assertThat(stored.getCheckoutUrl()).isEqualTo("https://checkout.test/" + stored.getId());
        assertThat(stored.getPreferenceId()).isEqualTo("pref-" + stored.getId());
    }

    @Test
    void theStoredInstantsHaveNoFractionOfASecond() {
        clock.setInstant(Instant.parse("2026-01-31T15:00:00.122094500Z"));
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "1001");

        Checkout stored = checkouts.findById(checkout.getId()).orElseThrow();
        assertThat(stored.getCreatedAt()).isEqualTo(NOW);
        assertThat(stored.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(gateway.requests.getFirst().expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(confirmation.payment().orElseThrow().getCreatedAt()).isEqualTo(NOW);
        Subscription active = subscriptions.findById(subscription.getId()).orElseThrow();
        assertThat(active.getStartsAt()).contains(NOW);
        assertThat(active.getExpiresAt()).contains(Instant.parse("2026-02-28T15:00:00Z"));
    }

    @Test
    void anOpenCheckoutIsReusedUntilItExpires() {
        CheckoutResult first = service.createCheckout(ADMINISTRATOR, subscription.getId());
        clock.advance(Duration.ofMinutes(10));

        CheckoutResult again = service.createCheckout(ADMINISTRATOR, subscription.getId());

        assertThat(again.created()).isFalse();
        assertThat(again.checkout().getId()).isEqualTo(first.checkout().getId());
        assertThat(gateway.requests).hasSize(1);

        clock.advance(Duration.ofMinutes(21));
        assertThat(service.createCheckout(ADMINISTRATOR, subscription.getId()).created()).isTrue();
        assertThat(gateway.requests).hasSize(2);
    }

    @Test
    void onlyAnAdministratorOfTheBuildingCanCreateOrConfirmACheckout() {
        UUID id = subscription.getId();

        assertThatThrownBy(() -> service.createCheckout(OTHER_ADMINISTRATOR, id))
                .isInstanceOf(SubscriptionNotFoundException.class);
        assertThatThrownBy(() -> service.confirm(OTHER_ADMINISTRATOR, id, "123"))
                .isInstanceOf(SubscriptionNotFoundException.class);
        assertThatThrownBy(() -> service.createCheckout(ADMINISTRATOR, UUID.randomUUID()))
                .isInstanceOf(SubscriptionNotFoundException.class);
        assertThat(gateway.requests).isEmpty();
    }

    @Test
    void anApprovedPaymentActivatesTheSubscriptionAndPaysTheCheckout() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        clock.advance(Duration.ofMinutes(2));

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "1001");

        assertThat(confirmation.outcome()).isEqualTo(PaymentConfirmation.Outcome.APPROVED);
        assertThat(confirmation.created()).isTrue();
        assertThat(confirmation.payment()).hasValueSatisfying(payment -> {
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
            assertThat(payment.getProvider()).isEqualTo(PaymentProvider.MERCADOPAGO);
            assertThat(payment.getProviderPaymentId()).isEqualTo("1001");
            assertThat(payment.getMethod()).contains("visa");
            assertThat(payment.getAmount()).isEqualTo(MONTHLY.getPrice());
        });
        Subscription stored = subscriptions.stored(subscription.getId());
        assertThat(stored.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(stored.getExpiresAt()).contains(Instant.parse("2026-02-28T15:02:00Z"));
        assertThat(checkouts.findById(checkout.getId()).orElseThrow().getStatus()).isEqualTo(Checkout.Status.PAID);
        assertThat(outbox.of(PaymentRecorded.class)).singleElement().satisfies(event -> {
            assertThat(event.paymentId()).isEqualTo(confirmation.payment().orElseThrow().getId());
            assertThat(event.ownerId()).isEqualTo(ADMINISTRATOR.userId());
            assertThat(event.buildingId()).isEqualTo(BUILDING_ID);
            assertThat(event.amount()).isEqualByComparingTo("199.00");
            assertThat(event.currency()).isEqualTo("PEN");
            assertThat(event.status()).isEqualTo("APPROVED");
            assertThat(event.method()).isEqualTo("visa");
        });
        assertThat(outbox.of(SubscriptionChanged.class)).singleElement().satisfies(event -> {
            assertThat(event.status()).isEqualTo("ACTIVE");
            assertThat(event.startsAt()).isEqualTo(Instant.parse("2026-01-31T15:02:00Z"));
            assertThat(event.expiresAt()).isEqualTo(Instant.parse("2026-02-28T15:02:00Z"));
        });
    }

    @Test
    void theSamePaymentIdConfirmedTwiceRenewsOnce() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        service.confirm(ADMINISTRATOR, subscription.getId(), "1001");
        Optional<Instant> expiry = subscriptions.stored(subscription.getId()).getExpiresAt();

        PaymentConfirmation again = service.confirm(ADMINISTRATOR, subscription.getId(), "1001");

        assertThat(again.created()).isFalse();
        assertThat(again.outcome()).isEqualTo(PaymentConfirmation.Outcome.APPROVED);
        assertThat(outbox.of(PaymentRecorded.class)).as("announced once").hasSize(1);
        assertThat(outbox.of(SubscriptionChanged.class)).as("announced once").hasSize(1);
        assertThat(subscriptions.stored(subscription.getId()).getExpiresAt()).isEqualTo(expiry);
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).hasSize(1);
        assertThat(gateway.lookups).as("a stored payment is not read again from the provider").isEqualTo(1);
    }

    @Test
    void aPaymentStoredByAConcurrentConfirmationIsAnsweredWithTheStoredOne() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        subscriptions.beforeNextSave(() -> service.confirm(ADMINISTRATOR, subscription.getId(), "1001"));

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "1001");

        assertThat(confirmation.created()).isFalse();
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).hasSize(1);
    }

    @Test
    void aRejectedPaymentIsRecordedAndTheSubscriptionStaysPending() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1002", ProviderPayment.Status.REJECTED, "199.00", "PEN", checkout.getId().toString());

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "1002");

        assertThat(confirmation.outcome()).isEqualTo(PaymentConfirmation.Outcome.REJECTED);
        assertThat(subscriptions.stored(subscription.getId()).getStatus())
                .isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).singleElement()
                .satisfies(payment -> assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED));
        assertThat(checkouts.findById(checkout.getId()).orElseThrow().getStatus()).isEqualTo(Checkout.Status.OPEN);
        assertThat(outbox.events).singleElement().isInstanceOfSatisfying(PaymentRecorded.class,
                event -> assertThat(event.status()).isEqualTo("REJECTED"));
    }

    @Test
    void aPendingPaymentStoresNothing() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("1003", ProviderPayment.Status.PENDING, "199.00", "PEN", checkout.getId().toString());

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "1003");

        assertThat(confirmation.outcome()).isEqualTo(PaymentConfirmation.Outcome.PENDING);
        assertThat(confirmation.payment()).isEmpty();
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).isEmpty();
    }

    @Test
    void aPaymentOfAnotherSubscriptionAnotherAmountOrAnotherCurrencyActivatesNothing() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        Subscription other = subscriptions.save(Subscription.choose(UUID.randomUUID(), ADMINISTRATOR.userId(),
                UUID.randomUUID(), MONTHLY, NOW));
        AdministratorContext ofBoth = new AdministratorContext(ADMINISTRATOR.userId(),
                Set.of(BUILDING_ID, other.getBuildingId()));
        gateway.reports("2001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        gateway.reports("2002", ProviderPayment.Status.APPROVED, "1.00", "PEN", checkout.getId().toString());
        gateway.reports("2003", ProviderPayment.Status.APPROVED, "199.00", "USD", checkout.getId().toString());
        gateway.reports("2004", ProviderPayment.Status.APPROVED, "199.00", "PEN", "not-a-checkout");
        gateway.reports("2005", ProviderPayment.Status.OTHER, "199.00", "PEN", checkout.getId().toString());
        UUID otherId = other.getId();
        UUID id = subscription.getId();

        assertThatThrownBy(() -> service.confirm(ofBoth, otherId, "2001"))
                .isInstanceOf(CheckoutMismatchException.class);
        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "2002"))
                .isInstanceOf(CheckoutMismatchException.class);
        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "2003"))
                .isInstanceOf(CheckoutMismatchException.class);
        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "2004"))
                .isInstanceOf(CheckoutMismatchException.class);
        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "2005"))
                .isInstanceOf(CheckoutMismatchException.class);
        assertThat(subscriptions.stored(id).getStatus()).isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThat(subscriptions.stored(otherId).getPayments()).isEmpty();
    }

    @Test
    void theAmountIsCheckedAgainstTheCheckoutEvenIfThePlanChangesLater() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("3001", ProviderPayment.Status.APPROVED, "199", "PEN", checkout.getId().toString());

        PaymentConfirmation confirmation = service.confirm(ADMINISTRATOR, subscription.getId(), "3001");

        assertThat(confirmation.outcome()).isEqualTo(PaymentConfirmation.Outcome.APPROVED);
    }

    @Test
    void anUnknownOrMalformedPaymentIdIsRejected() {
        UUID id = subscription.getId();

        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "999"))
                .isInstanceOf(ProviderPaymentNotFoundException.class);
        assertThatThrownBy(() -> service.confirm(ADMINISTRATOR, id, "../../v1/users"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCancelledSubscriptionCannotBePaid() {
        UUID id = UUID.randomUUID();
        subscriptions.save(new Subscription(id, ADMINISTRATOR.userId(), UUID.randomUUID(), MONTHLY,
                SubscriptionStatus.CANCELLED, null, null, NOW, List.of()));
        AdministratorContext administrator = new AdministratorContext(ADMINISTRATOR.userId(),
                Set.of(subscriptions.stored(id).getBuildingId()));

        assertThatThrownBy(() -> service.createCheckout(administrator, id))
                .isInstanceOf(SubscriptionNotPayableException.class)
                .hasMessage(SubscriptionNotPayableException.CANCELLED);
        assertThat(gateway.requests).isEmpty();
    }

    @Test
    void anExpiredSubscriptionCannotBePaidOnceTheBuildingHasANewOne() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("4001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        service.confirm(ADMINISTRATOR, subscription.getId(), "4001");
        clock.setInstant(Instant.parse("2026-03-15T00:00:00Z"));
        Subscription expired = subscriptions.stored(subscription.getId());
        expired.expireIfDue(clock.instant());
        subscriptions.save(expired);
        subscriptions.save(Subscription.choose(UUID.randomUUID(), ADMINISTRATOR.userId(), BUILDING_ID, MONTHLY,
                clock.instant()));
        UUID id = subscription.getId();

        assertThatThrownBy(() -> service.createCheckout(ADMINISTRATOR, id))
                .isInstanceOf(SubscriptionNotPayableException.class)
                .hasMessage(SubscriptionNotPayableException.REPLACED);
    }

    @Test
    void aNotifiedApprovedPaymentActivatesTheSubscriptionWithoutAnAdministrator() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("5001", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());

        Optional<PaymentConfirmation> confirmation = service.confirmNotified("5001");

        assertThat(confirmation).hasValueSatisfying(applied -> {
            assertThat(applied.outcome()).isEqualTo(PaymentConfirmation.Outcome.APPROVED);
            assertThat(applied.created()).isTrue();
        });
        assertThat(subscriptions.stored(subscription.getId()).getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(checkouts.findById(checkout.getId()).orElseThrow().getStatus()).isEqualTo(Checkout.Status.PAID);
    }

    @Test
    void aPaymentNotifiedTwiceAndConfirmedByTheBuyerIsAppliedOnce() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("5002", ProviderPayment.Status.APPROVED, "199.00", "PEN", checkout.getId().toString());
        service.confirmNotified("5002");
        Optional<Instant> expiry = subscriptions.stored(subscription.getId()).getExpiresAt();

        Optional<PaymentConfirmation> again = service.confirmNotified("5002");
        PaymentConfirmation buyer = service.confirm(ADMINISTRATOR, subscription.getId(), "5002");

        assertThat(again).hasValueSatisfying(applied -> assertThat(applied.created()).isFalse());
        assertThat(buyer.created()).isFalse();
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).hasSize(1);
        assertThat(subscriptions.stored(subscription.getId()).getExpiresAt()).isEqualTo(expiry);
        assertThat(outbox.of(PaymentRecorded.class)).as("announced once").hasSize(1);
        assertThat(outbox.of(SubscriptionChanged.class)).as("announced once").hasSize(1);
    }

    @Test
    void aNotifiedPendingOrRefundedPaymentStoresNothing() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("5003", ProviderPayment.Status.PENDING, "199.00", "PEN", checkout.getId().toString());
        gateway.reports("5004", ProviderPayment.Status.OTHER, "199.00", "PEN", checkout.getId().toString());

        assertThat(service.confirmNotified("5003")).isEmpty();
        assertThat(service.confirmNotified("5004")).isEmpty();
        assertThat(subscriptions.stored(subscription.getId()).getPayments()).isEmpty();
    }

    @Test
    void aNotifiedPaymentThatIsNotOfACheckoutOfRumiOrDoesNotMatchIsIgnored() {
        Checkout checkout = service.createCheckout(ADMINISTRATOR, subscription.getId()).checkout();
        gateway.reports("5005", ProviderPayment.Status.APPROVED, "199.00", "PEN", "not-a-checkout");
        gateway.reports("5006", ProviderPayment.Status.APPROVED, "199.00", "PEN", UUID.randomUUID().toString());
        gateway.reports("5007", ProviderPayment.Status.APPROVED, "1.00", "PEN", checkout.getId().toString());

        assertThat(service.confirmNotified("5005")).isEmpty();
        assertThat(service.confirmNotified("5006")).isEmpty();
        assertThat(service.confirmNotified("5007")).as("another amount").isEmpty();
        assertThat(subscriptions.stored(subscription.getId()).getStatus())
                .isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        assertThat(outbox.events).isEmpty();
    }

    @Test
    void aNotifiedPaymentThatTheProviderDoesNotKnowOrAMalformedIdIsRejected() {
        assertThatThrownBy(() -> service.confirmNotified("999"))
                .isInstanceOf(ProviderPaymentNotFoundException.class);
        assertThatThrownBy(() -> service.confirmNotified("../../v1/users"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** A provider whose payments the test scripts; its checkout pages are https://checkout.test/<checkout id>. */
    private static final class ScriptedGateway implements PaymentGateway {

        final List<CheckoutRequest> requests = new ArrayList<>();
        final Map<String, ProviderPayment> payments = new HashMap<>();
        int lookups;

        void reports(String id, ProviderPayment.Status status, String amount, String currency, String reference) {
            payments.put(id, new ProviderPayment(id, status, new BigDecimal(amount), currency, reference, "visa",
                    status == ProviderPayment.Status.APPROVED ? NOW : null));
        }

        @Override
        public PaymentProvider provider() {
            return PaymentProvider.MERCADOPAGO;
        }

        @Override
        public CheckoutSession createCheckout(CheckoutRequest request) {
            requests.add(request);
            return new CheckoutSession("pref-" + request.checkoutId(), "https://checkout.test/" + request.checkoutId());
        }

        @Override
        public Optional<ProviderPayment> findPayment(String providerPaymentId) {
            lookups++;
            return Optional.ofNullable(payments.get(providerPaymentId));
        }
    }
}
