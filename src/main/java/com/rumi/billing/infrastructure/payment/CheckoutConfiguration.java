package com.rumi.billing.infrastructure.payment;

import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.application.CheckoutApplicationService;
import com.rumi.billing.domain.repository.CheckoutRepository;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import com.rumi.billing.domain.service.PaymentGateway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * Wires the checkout use cases with the frontend the buyer returns to and the time a checkout page lives
 * (rumi.payments.*).
 */
@Configuration
public class CheckoutConfiguration {

    @Bean
    @SuppressWarnings("java:S107")
    public CheckoutApplicationService checkoutApplicationService(SubscriptionRepository subscriptions,
                                                                 CheckoutRepository checkouts, PaymentGateway gateway,
                                                                 BillingEventOutbox events, Clock clock,
                                                                 TransactionTemplate transactions,
                                                                 PaymentsProperties properties) {
        return new CheckoutApplicationService(subscriptions, checkouts, gateway, events, clock, transactions,
                properties.frontendBaseUrl(), properties.checkoutTtl());
    }
}
