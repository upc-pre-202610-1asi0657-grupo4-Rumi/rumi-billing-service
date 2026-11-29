package com.rumi.billing.infrastructure.payment;

import com.rumi.billing.domain.service.PaymentGateway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentsConfigurationTest {

    private static final String TOKEN = "TEST-stub-token-for-this-test-only";

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(PaymentsConfiguration.class);

    @Test
    void theFakeIsTheDefaultAlsoWhenTheProviderIsEmpty() {
        context.run(started -> assertThat(started.getBean(PaymentGateway.class))
                .isInstanceOf(FakePaymentGateway.class));
        context.withPropertyValues("rumi.payments.provider=")
                .run(started -> assertThat(started.getBean(PaymentGateway.class))
                        .isInstanceOf(FakePaymentGateway.class));
    }

    @Test
    void mercadoPagoStartsWithAnAccessToken() {
        context.withPropertyValues("rumi.payments.provider=mercadopago",
                        "rumi.payments.mercadopago.access-token=" + TOKEN)
                .run(started -> assertThat(started.getBean(PaymentGateway.class))
                        .isInstanceOf(MercadoPagoPaymentGateway.class));
    }

    @Test
    void mercadoPagoDoesNotStartWithoutTheAccessToken() {
        context.withPropertyValues("rumi.payments.provider=mercadopago")
                .run(started -> assertThat(started).getFailure().rootCause()
                        .hasMessageContaining("needs MERCADOPAGO_ACCESS_TOKEN"));
    }

    @Test
    void aWrongCheckoutUrlOrProviderDoesNotStartAndTheTokenIsNeverShown() {
        context.withPropertyValues("rumi.payments.provider=mercadopago",
                        "rumi.payments.mercadopago.access-token=" + TOKEN,
                        "rumi.payments.mercadopago.checkout-url=staging")
                .run(started -> assertThat(started).getFailure().rootCause()
                        .hasMessage("rumi.payments.mercadopago.checkout-url must be sandbox or production")
                        .hasMessageNotContaining(TOKEN));
        context.withPropertyValues("rumi.payments.provider=culqi")
                .run(started -> assertThat(started).getFailure().rootCause()
                        .hasMessage("Unknown rumi.payments.provider 'culqi'; expected fake or mercadopago"));
    }
}
