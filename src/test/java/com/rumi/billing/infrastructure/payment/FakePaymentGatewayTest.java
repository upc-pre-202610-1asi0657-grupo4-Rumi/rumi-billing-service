package com.rumi.billing.infrastructure.payment;

import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.ProviderPayment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FakePaymentGatewayTest {

    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00Z");
    private static final String RETURN_URL = "http://localhost:4200/building/b-1/billing/result";

    private final FakePaymentGateway gateway = new FakePaymentGateway(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theCheckoutUrlGoesStraightBackToTheFrontendWithAnApprovedPayment() {
        UUID checkoutId = UUID.randomUUID();

        CheckoutSession session = gateway.createCheckout(request(checkoutId));

        assertThat(gateway.provider()).isEqualTo(PaymentProvider.FAKE);
        assertThat(session.preferenceId()).isEqualTo("fake-pref-" + checkoutId);
        assertThat(session.checkoutUrl()).startsWith(RETURN_URL + "?")
                .contains("status=approved")
                .contains("payment_id=fake-" + checkoutId)
                .contains("external_reference=" + checkoutId);
    }

    @Test
    void answersForTheApprovedPendingAndRejectedPaymentsOfItsCheckouts() {
        UUID checkoutId = UUID.randomUUID();
        gateway.createCheckout(request(checkoutId));

        ProviderPayment approved = gateway.findPayment("fake-" + checkoutId).orElseThrow();
        assertThat(approved.status()).isEqualTo(ProviderPayment.Status.APPROVED);
        assertThat(approved.amount()).isEqualByComparingTo("199.00");
        assertThat(approved.currency()).isEqualTo("PEN");
        assertThat(approved.externalReference()).isEqualTo(checkoutId.toString());
        assertThat(approved.approvedAt()).isEqualTo(NOW);
        assertThat(gateway.findPayment("fake-pending-" + checkoutId)).get()
                .extracting(ProviderPayment::status).isEqualTo(ProviderPayment.Status.PENDING);
        assertThat(gateway.findPayment("fake-rejected-" + checkoutId)).get()
                .extracting(ProviderPayment::status).isEqualTo(ProviderPayment.Status.REJECTED);
    }

    @Test
    void knowsNothingAboutOtherPayments() {
        assertThat(gateway.findPayment("fake-" + UUID.randomUUID())).isEmpty();
        assertThat(gateway.findPayment("fake-not-a-checkout")).isEmpty();
        assertThat(gateway.findPayment("1234567890")).isEmpty();
    }

    private static CheckoutRequest request(UUID checkoutId) {
        return new CheckoutRequest(checkoutId, "MONTHLY", "Rumi · Plan mensual",
                new Money(new BigDecimal("199.00"), "PEN"), RETURN_URL, NOW.plusSeconds(1800));
    }
}
