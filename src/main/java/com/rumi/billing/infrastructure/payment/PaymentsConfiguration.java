package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.service.PaymentGateway;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Wires the PaymentGateway chosen by rumi.payments.provider: fake by default (also when empty) or mercadopago. With
 * mercadopago the service does not start without MERCADOPAGO_ACCESS_TOKEN; the error never shows its value.
 */
@Configuration
@EnableConfigurationProperties(PaymentsProperties.class)
public class PaymentsConfiguration {

    @Bean
    public PaymentGateway paymentGateway(PaymentsProperties properties, ObjectMapper objectMapper, Clock clock) {
        return switch (properties.provider()) {
            case "fake" -> new FakePaymentGateway(clock);
            case "mercadopago" -> new MercadoPagoPaymentGateway(properties.mercadopago(), objectMapper);
            default -> throw new IllegalStateException(
                    "Unknown rumi.payments.provider '" + properties.provider() + "'; expected fake or mercadopago");
        };
    }
}
