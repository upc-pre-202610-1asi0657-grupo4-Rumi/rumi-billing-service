package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.PaymentGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class PaymentsConfigurationTest {

    private static final String WARNING = "Mercado Pago auto_return is off";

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

    @Test
    void anExplicitAutoReturnWinsOverTheFrontendUrl(CapturedOutput output) {
        mercadoPago("rumi.payments.frontend-base-url=http://localhost:4200",
                "rumi.payments.mercadopago.auto-return=true")
                .run(started -> assertThat(sendsAutoReturn(started)).isTrue());
        mercadoPago("rumi.payments.frontend-base-url=https://app.rumi.pe",
                "rumi.payments.mercadopago.auto-return=false")
                .run(started -> assertThat(sendsAutoReturn(started)).isFalse());
        assertThat(output).doesNotContain(WARNING);
    }

    @Test
    void withoutAutoReturnALocalOrHttpFrontendTurnsItOffWithAWarning(CapturedOutput output) {
        mercadoPago("rumi.payments.frontend-base-url=http://localhost:4200")
                .run(started -> assertThat(sendsAutoReturn(started)).isFalse());
        mercadoPago("rumi.payments.frontend-base-url=http://app.rumi.pe",
                "rumi.payments.mercadopago.auto-return=")
                .run(started -> assertThat(sendsAutoReturn(started)).isFalse());

        assertThat(output).contains(WARNING).doesNotContain(TOKEN).doesNotContain("app.rumi.pe")
                .doesNotContain("localhost:4200");
    }

    @Test
    void withoutAutoReturnAPublicHttpsFrontendKeepsIt(CapturedOutput output) {
        mercadoPago("rumi.payments.frontend-base-url=https://app.rumi.pe")
                .run(started -> assertThat(sendsAutoReturn(started)).isTrue());
        assertThat(output).doesNotContain(WARNING);
    }

    @ParameterizedTest
    @CsvSource({
            "https://app.rumi.pe, true",
            "https://203.0.113.10:8443, true",
            "http://app.rumi.pe, false",
            "https://localhost:4200, false",
            "https://rumi.localhost, false",
            "https://rumi.local, false",
            "https://127.0.0.1, false",
            "https://192.168.1.20, false",
            "https://10.0.0.5, false",
            "https://172.20.0.3, false",
            "https://[::1]:4200, false",
            "not a url, false"
    })
    void onlyAPublicHttpsUrlCountsAsPublic(String url, boolean expected) {
        assertThat(PaymentsProperties.isPublicHttps(url)).isEqualTo(expected);
    }

    private ApplicationContextRunner mercadoPago(String... properties) {
        return context.withPropertyValues("rumi.payments.provider=mercadopago",
                "rumi.payments.mercadopago.access-token=" + TOKEN).withPropertyValues(properties);
    }

    private static boolean sendsAutoReturn(AssertableApplicationContext started) throws Exception {
        MercadoPagoPaymentGateway gateway = (MercadoPagoPaymentGateway) started.getBean(PaymentGateway.class);
        String body = gateway.preference(new CheckoutRequest(UUID.randomUUID(), "MONTHLY", "Rumi · Plan mensual",
                new Money(new BigDecimal("199.00"), "PEN"), "http://localhost:4200/building/b/billing/result",
                Instant.parse("2026-11-29T12:00:00Z")));
        return new ObjectMapper().readTree(body).has("auto_return");
    }
}
