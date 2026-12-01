package com.rumi.billing.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.rumi.billing.domain.model.BillingFixtures.MONTHLY;
import static com.rumi.billing.domain.model.BillingFixtures.NOW;
import static com.rumi.billing.domain.model.BillingFixtures.SUBSCRIPTION_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    @Test
    void anApprovedPaymentKeepsTheProviderItsPaymentIdAndTheMethodButNoCardData() {
        UUID id = UUID.randomUUID();

        Payment payment = Payment.approved(id, SUBSCRIPTION_ID, MONTHLY.getPrice(), PaymentProvider.MERCADOPAGO,
                "1325438765", "visa", NOW);

        assertThat(payment.getId()).isEqualTo(id);
        assertThat(payment.getSubscriptionId()).isEqualTo(SUBSCRIPTION_ID);
        assertThat(payment.getAmount()).isEqualTo(MONTHLY.getPrice());
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(payment.isApproved()).isTrue();
        assertThat(payment.getProvider()).isEqualTo(PaymentProvider.MERCADOPAGO);
        assertThat(payment.getProviderPaymentId()).isEqualTo("1325438765");
        assertThat(payment.getMethod()).contains("visa");
        assertThat(payment.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void aRejectedPaymentIsNotApprovedAndMayHaveNoMethod() {
        Payment payment = Payment.rejected(UUID.randomUUID(), SUBSCRIPTION_ID, MONTHLY.getPrice(),
                PaymentProvider.FAKE, "fake-rejected-1", " ", NOW);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REJECTED);
        assertThat(payment.isApproved()).isFalse();
        assertThat(payment.getMethod()).isEmpty();
    }

    @Test
    void requiresAProviderPaymentIdOfAtMost64Characters() {
        assertThatThrownBy(() -> Payment.approved(UUID.randomUUID(), SUBSCRIPTION_ID, MONTHLY.getPrice(),
                PaymentProvider.FAKE, " ", null, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Provider payment id is required");
        assertThatThrownBy(() -> Payment.approved(UUID.randomUUID(), SUBSCRIPTION_ID, MONTHLY.getPrice(),
                PaymentProvider.FAKE, "1".repeat(65), null, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Provider payment id must have at most 64 characters");
    }
}
