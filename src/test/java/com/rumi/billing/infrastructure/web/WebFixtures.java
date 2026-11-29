package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.AdministratorContext;
import com.rumi.billing.domain.model.BillingFixtures;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.PaymentStatus;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class WebFixtures {

    static final UUID OWNER_ID = BillingFixtures.OWNER_ID;
    static final UUID BUILDING_ID = BillingFixtures.BUILDING_ID;
    static final UUID SUBSCRIPTION_ID = BillingFixtures.SUBSCRIPTION_ID;
    static final AdministratorContext ADMINISTRATOR = new AdministratorContext(OWNER_ID, Set.of(BUILDING_ID));
    static final UUID PAYMENT_ID = UUID.fromString("1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f");
    static final Instant CREATED_AT = Instant.parse("2026-11-21T15:00:00Z");
    static final Instant PAID_AT = Instant.parse("2026-11-21T15:05:00Z");

    private WebFixtures() {
    }

    static MockHttpServletRequestBuilder asAdministrator(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", OWNER_ID.toString()).header("X-Role", "ADMINISTRATOR")
                .header("X-Building-Id", BUILDING_ID.toString());
    }

    static Subscription pending() {
        return new Subscription(SUBSCRIPTION_ID, OWNER_ID, BUILDING_ID, BillingFixtures.MONTHLY,
                SubscriptionStatus.PENDING_PAYMENT, null, null, CREATED_AT, List.of());
    }

    static Payment payment(PaymentStatus status) {
        return new Payment(PAYMENT_ID, SUBSCRIPTION_ID, BillingFixtures.MONTHLY.getPrice(), status,
                PaymentProvider.MERCADOPAGO, status == PaymentStatus.APPROVED ? "1325438765" : "1325438766", "visa",
                PAID_AT);
    }

    static Subscription active() {
        return new Subscription(SUBSCRIPTION_ID, OWNER_ID, BUILDING_ID, BillingFixtures.MONTHLY,
                SubscriptionStatus.ACTIVE, PAID_AT, Instant.parse("2026-12-21T15:05:00Z"), CREATED_AT,
                List.of(payment(PaymentStatus.APPROVED)));
    }
}
