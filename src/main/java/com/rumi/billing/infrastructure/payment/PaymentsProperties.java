package com.rumi.billing.infrastructure.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

/**
 * rumi.payments.*: the provider (fake or mercadopago), the frontend the buyer returns to, how long a checkout page
 * accepts payments and the settings of the Mercado Pago adapter. The access token comes only from the environment
 * (MERCADOPAGO_ACCESS_TOKEN) and is never logged.
 *
 * @param provider        fake (default, also when empty) or mercadopago
 * @param frontendBaseUrl base URL of the frontend; the buyer returns to {@code <it>/building/<id>/billing/result}
 * @param checkoutTtl     how long a checkout page accepts payments; another request in that time reuses it
 * @param mercadopago     settings of the Mercado Pago adapter
 */
@ConfigurationProperties(prefix = "rumi.payments")
public record PaymentsProperties(String provider, String frontendBaseUrl, Duration checkoutTtl,
                                 MercadoPago mercadopago) {

    public PaymentsProperties {
        provider = provider == null || provider.isBlank() ? "fake" : provider.trim().toLowerCase(Locale.ROOT);
        frontendBaseUrl = frontendBaseUrl == null || frontendBaseUrl.isBlank()
                ? "http://localhost:4200" : frontendBaseUrl.replaceAll("/+$", "");
        checkoutTtl = Objects.requireNonNullElse(checkoutTtl, Duration.ofMinutes(30));
        mercadopago = Objects.requireNonNullElseGet(mercadopago,
                () -> new MercadoPago(null, null, null, true, null, null, null));
    }

    /**
     * @param accessToken         access token of the seller (MERCADOPAGO_ACCESS_TOKEN); test credentials for the demo
     * @param baseUrl             API of Mercado Pago; tests point it to a local stub
     * @param checkoutUrl         sandbox (sandbox_init_point) or production (init_point)
     * @param autoReturn          send the buyer back to the frontend at once after an approved payment
     * @param statementDescriptor text on the statement of the buyer
     * @param connectTimeout      to open the connection to Mercado Pago
     * @param readTimeout         to wait for its answer
     */
    public record MercadoPago(String accessToken, String baseUrl, String checkoutUrl, boolean autoReturn,
                              String statementDescriptor, Duration connectTimeout, Duration readTimeout) {

        public MercadoPago {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.mercadopago.com" : baseUrl;
            checkoutUrl = checkoutUrl == null || checkoutUrl.isBlank()
                    ? "sandbox" : checkoutUrl.trim().toLowerCase(Locale.ROOT);
            statementDescriptor = statementDescriptor == null || statementDescriptor.isBlank()
                    ? "RUMI" : statementDescriptor;
            connectTimeout = Objects.requireNonNullElse(connectTimeout, Duration.ofSeconds(3));
            readTimeout = Objects.requireNonNullElse(readTimeout, Duration.ofSeconds(10));
        }

        /** Never prints the token. */
        @Override
        public String toString() {
            return "MercadoPago[baseUrl=" + baseUrl + ", checkoutUrl=" + checkoutUrl + ", autoReturn=" + autoReturn
                    + ", accessToken=" + (accessToken == null || accessToken.isBlank() ? "<none>" : "<set>") + "]";
        }
    }
}
