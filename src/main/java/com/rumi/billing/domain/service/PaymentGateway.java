package com.rumi.billing.domain.service;

import com.rumi.billing.domain.model.PaymentProvider;

import java.util.Optional;

/**
 * Anti-Corruption Layer port to the hosted payment page (Mercado Pago Checkout Pro). Billing never sees card data:
 * it asks the provider for a checkout page with the price of the plan, the buyer pays there, and Billing reads the
 * payment back from the provider to confirm it. rumi.payments.provider selects the adapter: fake (default) or
 * mercadopago.
 */
public interface PaymentGateway {

    PaymentProvider provider();

    /**
     * Creates the checkout page for one payment.
     *
     * @throws PaymentGatewayUnavailableException  when the provider did not answer (retrying later can work)
     * @throws PaymentGatewayMisconfiguredException when the provider refused the request (credentials, payload)
     */
    CheckoutSession createCheckout(CheckoutRequest request);

    /**
     * Reads a payment from the provider, which is the only source of truth about it.
     *
     * @return empty when the provider does not know the payment
     * @throws PaymentGatewayUnavailableException  when the provider did not answer
     * @throws PaymentGatewayMisconfiguredException when the provider refused the request
     */
    Optional<ProviderPayment> findPayment(String providerPaymentId);
}
