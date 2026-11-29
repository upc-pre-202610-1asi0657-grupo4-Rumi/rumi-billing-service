package com.rumi.billing.infrastructure.payment;

import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.PaymentGateway;
import com.rumi.billing.domain.service.ProviderPayment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PaymentGateway that charges nothing (rumi.payments.provider=fake, the default). Its checkout URL skips the payment
 * page and goes straight back to the frontend as Mercado Pago would after an approved payment:
 * {@code <return URL>?status=approved&payment_id=fake-<checkout id>&external_reference=<checkout id>}.
 * <p>
 * It remembers the checkouts in memory (lost on restart) and answers for these payment ids:
 * {@code fake-<checkout id>} approved, {@code fake-pending-<checkout id>} pending and
 * {@code fake-rejected-<checkout id>} rejected, always with the amount of the checkout.
 */
public class FakePaymentGateway implements PaymentGateway {

    static final String APPROVED_PREFIX = "fake-";
    static final String PENDING_PREFIX = "fake-pending-";
    static final String REJECTED_PREFIX = "fake-rejected-";

    private static final Logger LOGGER = LoggerFactory.getLogger(FakePaymentGateway.class);

    private final Map<UUID, Money> checkouts = new ConcurrentHashMap<>();
    private final Clock clock;

    public FakePaymentGateway(Clock clock) {
        this.clock = clock;
    }

    @Override
    public PaymentProvider provider() {
        return PaymentProvider.FAKE;
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        checkouts.put(request.checkoutId(), request.amount());
        String id = request.checkoutId().toString();
        LOGGER.info("Fake checkout {} for {} {} (nothing is charged: rumi.payments.provider=fake)", id,
                request.amount().amount(), request.amount().currency());
        return new CheckoutSession("fake-pref-" + id, request.returnUrl() + "?collection_status=approved"
                + "&status=approved&payment_id=" + APPROVED_PREFIX + id + "&external_reference=" + id
                + "&preference_id=fake-pref-" + id);
    }

    @Override
    public Optional<ProviderPayment> findPayment(String providerPaymentId) {
        ProviderPayment.Status status;
        String checkout;
        if (providerPaymentId.startsWith(PENDING_PREFIX)) {
            status = ProviderPayment.Status.PENDING;
            checkout = providerPaymentId.substring(PENDING_PREFIX.length());
        } else if (providerPaymentId.startsWith(REJECTED_PREFIX)) {
            status = ProviderPayment.Status.REJECTED;
            checkout = providerPaymentId.substring(REJECTED_PREFIX.length());
        } else if (providerPaymentId.startsWith(APPROVED_PREFIX)) {
            status = ProviderPayment.Status.APPROVED;
            checkout = providerPaymentId.substring(APPROVED_PREFIX.length());
        } else {
            return Optional.empty();
        }
        UUID checkoutId;
        try {
            checkoutId = UUID.fromString(checkout);
        } catch (IllegalArgumentException notACheckout) {
            return Optional.empty();
        }
        Money amount = checkouts.get(checkoutId);
        if (amount == null) {
            return Optional.empty();
        }
        return Optional.of(new ProviderPayment(providerPaymentId, status, amount.amount(), amount.currency(),
                checkout, "fake", status == ProviderPayment.Status.APPROVED ? clock.instant() : null));
    }
}
