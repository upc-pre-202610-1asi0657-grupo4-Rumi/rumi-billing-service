package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.service.PaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Wires the PaymentGateway chosen by rumi.payments.provider: fake by default (also when empty) or mercadopago. With
 * mercadopago the service does not start without MERCADOPAGO_ACCESS_TOKEN; the error never shows its value, and
 * auto_return is decided here (see {@link PaymentsProperties#autoReturn()}).
 */
@Configuration
@EnableConfigurationProperties({PaymentsProperties.class, WebhookProperties.class})
public class PaymentsConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentsConfiguration.class);

    @Bean
    public PaymentGateway paymentGateway(PaymentsProperties properties, ObjectMapper objectMapper, Clock clock) {
        return switch (properties.provider()) {
            case "fake" -> new FakePaymentGateway(clock);
            case "mercadopago" -> mercadoPago(properties, objectMapper);
            default -> throw new IllegalStateException(
                    "Unknown rumi.payments.provider '" + properties.provider() + "'; expected fake or mercadopago");
        };
    }

    @Bean
    public MercadoPagoWebhookSignature mercadoPagoWebhookSignature(WebhookProperties webhook, Clock clock) {
        if (!webhook.configured()) {
            LOGGER.info("MERCADOPAGO_WEBHOOK_SECRET is not set: the Mercado Pago webhook refuses every notification "
                    + "and payments are confirmed only when the buyer comes back to Rumi.");
        }
        return new MercadoPagoWebhookSignature(webhook.secret(), webhook.tolerance(), clock);
    }

    private static MercadoPagoPaymentGateway mercadoPago(PaymentsProperties properties, ObjectMapper objectMapper) {
        if (properties.autoReturnTurnedOffForTheFrontend()) {
            LOGGER.warn("Mercado Pago auto_return is off: FRONTEND_BASE_URL is not a public HTTPS URL and Mercado Pago "
                    + "rejects it as a back URL with auto_return. The buyer returns with the button of the checkout "
                    + "page. Set MERCADOPAGO_AUTO_RETURN to choose explicitly.");
        }
        return new MercadoPagoPaymentGateway(properties.mercadopago().withAutoReturn(properties.autoReturn()),
                objectMapper);
    }
}
