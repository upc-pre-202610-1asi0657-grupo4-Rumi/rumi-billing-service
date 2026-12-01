package com.rumi.billing.application;

import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.domain.event.PaymentRecorded;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.domain.model.Checkout;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.Plan;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.repository.CheckoutRepository;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.PaymentGateway;
import com.rumi.billing.domain.service.ProviderPayment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Pays a subscription through the hosted checkout of the provider (Mercado Pago Checkout Pro, US24). Billing never
 * receives card data: it creates a checkout page with the price of the plan, the buyer pays there, and the frontend
 * sends back only the payment id, which Billing reads from the provider before trusting it.
 * <ul>
 *   <li>Only an administrator of the building of the subscription can use it; anyone else gets "not found".</li>
 *   <li>The price comes from the plan in the database, never from the client. An open checkout of the subscription
 *       with the same price is reused until it expires, so clicking twice does not create two pages.</li>
 *   <li>The confirmation checks that the payment belongs to a checkout of this subscription (external reference),
 *       with its amount and currency. An approved payment activates or renews the subscription once: a payment of
 *       the provider is stored once (unique per provider), so the same payment id sent again changes nothing. A
 *       rejected one is recorded; a pending one is not stored (the frontend confirms again later).</li>
 * </ul>
 * The calls to the provider run outside the database transactions, which only hold the rows they change.
 * <p>
 * The signed webhook of Mercado Pago ({@link #confirmNotified(String)}) applies the same confirmation without an
 * administrator: it covers payments that go from pending to approved later and buyers who close the tab before
 * coming back to Rumi. Its subscription is the one of the checkout in the external reference of the payment.
 */
public class CheckoutApplicationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CheckoutApplicationService.class);
    private static final Pattern PROVIDER_PAYMENT_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final SubscriptionRepository subscriptions;
    private final CheckoutRepository checkouts;
    private final PaymentGateway gateway;
    private final BillingEventOutbox events;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final String frontendBaseUrl;
    private final Duration checkoutTtl;

    @SuppressWarnings("java:S107")
    public CheckoutApplicationService(SubscriptionRepository subscriptions, CheckoutRepository checkouts,
                                      PaymentGateway gateway, BillingEventOutbox events, Clock clock,
                                      TransactionTemplate transactions, String frontendBaseUrl, Duration checkoutTtl) {
        this.subscriptions = subscriptions;
        this.checkouts = checkouts;
        this.gateway = gateway;
        this.events = events;
        this.clock = clock;
        this.transactions = transactions;
        this.frontendBaseUrl = frontendBaseUrl;
        this.checkoutTtl = checkoutTtl;
    }

    /**
     * The checkout page for the next payment of the subscription: an open one is reused, otherwise the provider
     * creates one with the price of the plan.
     */
    public CheckoutResult createCheckout(AdministratorContext administrator, UUID subscriptionId) {
        Instant now = Timestamps.now(clock);
        PaymentProvider provider = gateway.provider();
        Prepared prepared = transactions.execute(status -> {
            Subscription subscription = accessible(administrator, subscriptionId);
            requirePayable(subscription, now);
            Optional<Checkout> reusable = checkouts.findLatestBySubscriptionId(subscriptionId)
                    .filter(checkout -> checkout.isReusableAt(now, provider))
                    .filter(checkout -> checkout.getAmount().equals(subscription.getPlan().getPrice()));
            return new Prepared(subscription, reusable);
        });
        if (prepared.reusable().isPresent()) {
            return new CheckoutResult(prepared.reusable().get(), false);
        }
        Subscription subscription = prepared.subscription();
        Plan plan = subscription.getPlan();
        UUID checkoutId = UUID.randomUUID();
        Instant expiresAt = now.plus(checkoutTtl);
        CheckoutSession session = gateway.createCheckout(new CheckoutRequest(checkoutId, plan.getCode(),
                "Rumi · " + plan.getName(), plan.getPrice(), returnUrl(subscription), expiresAt));
        Checkout checkout = Checkout.open(checkoutId, subscriptionId, provider, session.preferenceId(),
                session.checkoutUrl(), plan.getPrice(), now, expiresAt);
        transactions.executeWithoutResult(status -> checkouts.save(checkout));
        return new CheckoutResult(checkout, true);
    }

    /**
     * Reads the payment from the provider and applies it to the subscription (see the class comment).
     *
     * @throws ProviderPaymentNotFoundException when the provider does not know the payment
     * @throws CheckoutMismatchException        when the payment does not match a checkout of this subscription
     */
    public PaymentConfirmation confirm(AdministratorContext administrator, UUID subscriptionId,
                                       String providerPaymentId) {
        if (providerPaymentId == null || !PROVIDER_PAYMENT_ID.matcher(providerPaymentId).matches()) {
            throw new IllegalArgumentException("The payment id is not valid");
        }
        PaymentProvider provider = gateway.provider();
        Optional<PaymentConfirmation> stored = transactions.execute(status ->
                storedConfirmation(accessible(administrator, subscriptionId), provider, providerPaymentId));
        if (stored.isPresent()) {
            return stored.get();
        }
        ProviderPayment payment = gateway.findPayment(providerPaymentId)
                .orElseThrow(ProviderPaymentNotFoundException::new);
        if (payment.status() == ProviderPayment.Status.PENDING) {
            return transactions.execute(status -> new PaymentConfirmation(PaymentConfirmation.Outcome.PENDING,
                    Optional.empty(), details(accessible(administrator, subscriptionId)), false));
        }
        if (payment.status() == ProviderPayment.Status.OTHER) {
            LOGGER.warn("Payment {} of {} cannot activate subscription {}: it was refunded or charged back",
                    providerPaymentId, provider, subscriptionId);
            throw new CheckoutMismatchException();
        }
        try {
            return transactions.execute(status -> apply(administrator::administers, subscriptionId, provider, payment));
        } catch (DataIntegrityViolationException concurrentConfirmation) {
            // Another request stored the same payment first: answer with it.
            return transactions.execute(status ->
                    storedConfirmation(accessible(administrator, subscriptionId), provider, providerPaymentId))
                    .orElseThrow(() -> concurrentConfirmation);
        }
    }

    /**
     * Applies a payment that Mercado Pago notified through the signed webhook (the signature is checked by the web
     * layer). It reads the payment from the provider, finds its checkout by the external reference and confirms it
     * exactly like {@link #confirm}: the same payment notified twice is applied once.
     *
     * @return the confirmation, or empty when there is nothing to apply: the payment is pending, refunded, or does
     *         not belong to a payable checkout of Rumi (the notification is acknowledged and ignored)
     * @throws ProviderPaymentNotFoundException when the provider does not know the payment
     */
    public Optional<PaymentConfirmation> confirmNotified(String providerPaymentId) {
        if (providerPaymentId == null || !PROVIDER_PAYMENT_ID.matcher(providerPaymentId).matches()) {
            throw new IllegalArgumentException("The payment id is not valid");
        }
        PaymentProvider provider = gateway.provider();
        ProviderPayment payment = gateway.findPayment(providerPaymentId)
                .orElseThrow(ProviderPaymentNotFoundException::new);
        if (payment.status() == ProviderPayment.Status.PENDING || payment.status() == ProviderPayment.Status.OTHER) {
            LOGGER.info("Notified payment {} of {} is {}: nothing to apply", providerPaymentId, provider,
                    payment.status());
            return Optional.empty();
        }
        Optional<UUID> subscriptionId = parse(payment.externalReference())
                .flatMap(checkoutId -> transactions.execute(status -> checkouts.findById(checkoutId)))
                .filter(checkout -> checkout.getProvider() == provider)
                .map(Checkout::getSubscriptionId);
        if (subscriptionId.isEmpty()) {
            LOGGER.warn("Notified payment {} of {} does not reference a checkout of Rumi", providerPaymentId,
                    provider);
            return Optional.empty();
        }
        try {
            return Optional.of(transactions.execute(status ->
                    apply(anyBuilding -> true, subscriptionId.get(), provider, payment)));
        } catch (DataIntegrityViolationException concurrentConfirmation) {
            // The return of the buyer (confirm) stored the same payment first: nothing else to do.
            return transactions.execute(status -> subscriptions.findById(subscriptionId.get())
                    .flatMap(subscription -> storedConfirmation(subscription, provider, providerPaymentId)));
        } catch (CheckoutMismatchException | SubscriptionNotPayableException | SubscriptionNotFoundException ignored) {
            LOGGER.warn("Notified payment {} of {} cannot be applied to subscription {}: {}", providerPaymentId,
                    provider, subscriptionId.get(), ignored.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private PaymentConfirmation apply(Predicate<UUID> canAccessBuilding, UUID subscriptionId,
                                      PaymentProvider provider, ProviderPayment reported) {
        Subscription subscription = subscriptions.findByIdForUpdate(subscriptionId)
                .filter(found -> canAccessBuilding.test(found.getBuildingId()))
                .orElseThrow(SubscriptionNotFoundException::new);
        Optional<PaymentConfirmation> stored = storedConfirmation(subscription, provider, reported.id());
        if (stored.isPresent()) {
            return stored.get();
        }
        Checkout checkout = matchingCheckout(subscription, provider, reported);
        Instant now = Timestamps.now(clock);
        requirePayable(subscription, now);
        Money amount = checkout.getAmount();
        Payment payment;
        if (reported.status() == ProviderPayment.Status.APPROVED) {
            payment = Payment.approved(UUID.randomUUID(), subscriptionId, amount, provider, reported.id(),
                    reported.method(), now);
            subscription.registerApprovedPayment(payment, now);
            checkout.markPaid();
            checkouts.save(checkout);
        } else {
            payment = Payment.rejected(UUID.randomUUID(), subscriptionId, amount, provider, reported.id(),
                    reported.method(), now);
            subscription.registerRejectedPayment(payment);
        }
        subscriptions.save(subscription);
        events.add(PaymentRecorded.of(subscription, payment));
        if (payment.isApproved()) {
            events.add(SubscriptionChanged.of(subscription, now));
        }
        LOGGER.info("Payment {} of {} {} for subscription {} (checkout {})", reported.id(), provider,
                payment.getStatus(), subscriptionId, checkout.getId());
        return new PaymentConfirmation(outcomeOf(payment), Optional.of(payment), details(subscription), true);
    }

    private Checkout matchingCheckout(Subscription subscription, PaymentProvider provider, ProviderPayment reported) {
        Optional<Checkout> checkout = parse(reported.externalReference())
                .flatMap(checkouts::findById)
                .filter(found -> found.belongsTo(subscription.getId()) && found.getProvider() == provider);
        boolean matches = checkout.isPresent()
                && reported.amount() != null
                && reported.amount().compareTo(checkout.get().getAmount().amount()) == 0
                && checkout.get().getAmount().currency().equals(reported.currency());
        if (!matches) {
            LOGGER.warn("Payment {} of {} does not match a checkout of subscription {}", reported.id(), provider,
                    subscription.getId());
            throw new CheckoutMismatchException();
        }
        return checkout.get();
    }

    private Optional<PaymentConfirmation> storedConfirmation(Subscription subscription, PaymentProvider provider,
                                                             String providerPaymentId) {
        return subscriptions.findPayment(provider, providerPaymentId).map(payment -> {
            if (!payment.getSubscriptionId().equals(subscription.getId())) {
                throw new CheckoutMismatchException();
            }
            return new PaymentConfirmation(outcomeOf(payment), Optional.of(payment), details(subscription), false);
        });
    }

    private Subscription accessible(AdministratorContext administrator, UUID subscriptionId) {
        return subscriptions.findById(subscriptionId)
                .filter(subscription -> administrator.administers(subscription.getBuildingId()))
                .orElseThrow(SubscriptionNotFoundException::new);
    }

    private void requirePayable(Subscription subscription, Instant now) {
        if (!subscription.isPayableAt(now)) {
            throw new SubscriptionNotPayableException(SubscriptionNotPayableException.CANCELLED);
        }
        if (subscription.statusAt(now) == SubscriptionStatus.EXPIRED) {
            boolean replaced = subscriptions.findOpenByBuildingIdForUpdate(subscription.getBuildingId())
                    .filter(open -> !open.getId().equals(subscription.getId()))
                    .isPresent();
            if (replaced) {
                throw new SubscriptionNotPayableException(SubscriptionNotPayableException.REPLACED);
            }
        }
    }

    private SubscriptionDetails details(Subscription subscription) {
        return new SubscriptionDetails(subscription, subscription.statusAt(Timestamps.now(clock)));
    }

    private String returnUrl(Subscription subscription) {
        return frontendBaseUrl + "/building/" + subscription.getBuildingId() + "/billing/result";
    }

    private static PaymentConfirmation.Outcome outcomeOf(Payment payment) {
        return payment.isApproved() ? PaymentConfirmation.Outcome.APPROVED : PaymentConfirmation.Outcome.REJECTED;
    }

    private static Optional<UUID> parse(String externalReference) {
        try {
            return externalReference == null ? Optional.empty() : Optional.of(UUID.fromString(externalReference));
        } catch (IllegalArgumentException notACheckout) {
            return Optional.empty();
        }
    }

    private record Prepared(Subscription subscription, Optional<Checkout> reusable) {
    }
}
