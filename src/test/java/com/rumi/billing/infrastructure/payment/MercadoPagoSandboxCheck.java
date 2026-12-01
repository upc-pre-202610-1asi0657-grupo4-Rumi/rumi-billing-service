package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.service.CheckoutRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Manual check against the sandbox of Mercado Pago, skipped unless MP_CHECK_ACCESS_TOKEN is set (test credentials
 * only). It creates ONE real preference with the same body as MercadoPagoPaymentGateway for an http://localhost
 * frontend, with auto_return as Billing decides it (MP_CHECK_AUTO_RETURN=true|false forces it, like
 * MERCADOPAGO_AUTO_RETURN), and prints only the HTTP status, the preference id, the host of the checkout URL and
 * whether auto_return was sent and accepted. It never prints the token, and nothing is paid.
 * <p>
 * Result on 2026-11-29: with auto_return and http://localhost back URLs, Mercado Pago answers
 * {@code 400 invalid_auto_return}.
 *
 * <pre>
 * MP_CHECK_ACCESS_TOKEN=&lt;test access token&gt; ./mvnw -q test -Dtest=MercadoPagoSandboxCheck \
 *   -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "MP_CHECK_ACCESS_TOKEN", matches = ".+")
class MercadoPagoSandboxCheck {

    @Test
    void createsOnePreferenceInTheSandbox() throws Exception {
        String token = System.getenv("MP_CHECK_ACCESS_TOKEN").trim();
        ObjectMapper objectMapper = new ObjectMapper();
        String forced = System.getenv("MP_CHECK_AUTO_RETURN");
        PaymentsProperties properties = new PaymentsProperties("mercadopago", "http://localhost:4200", null,
                new PaymentsProperties.MercadoPago(token, null, "sandbox",
                        forced == null || forced.isBlank() ? null : Boolean.valueOf(forced.trim()),
                        null, null, null));
        PaymentsProperties.MercadoPago settings = properties.mercadopago().withAutoReturn(properties.autoReturn());
        UUID checkoutId = UUID.randomUUID();
        String body = new MercadoPagoPaymentGateway(settings, objectMapper).preference(new CheckoutRequest(checkoutId,
                "MONTHLY", "Rumi · Plan mensual (sandbox check)", new Money(new BigDecimal("199.00"), "PEN"),
                "http://localhost:4200/building/" + UUID.randomUUID() + "/billing/result",
                Instant.now().plus(Duration.ofMinutes(30))));

        HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
                .send(HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/checkout/preferences"))
                        .timeout(Duration.ofSeconds(15))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .header("X-Idempotency-Key", checkoutId.toString())
                        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                        .build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        JsonNode answer = objectMapper.readTree(response.body());
        System.out.println("Mercado Pago sandbox check: HTTP " + response.statusCode());
        System.out.println("  auto_return sent: " + settings.autoReturn());
        if (response.statusCode() / 100 == 2) {
            System.out.println("  preference_id: " + answer.path("id").asText());
            System.out.println("  checkoutUrl host (sandbox_init_point): "
                    + URI.create(answer.path("sandbox_init_point").asText()).getHost());
            System.out.println("  init_point host: " + URI.create(answer.path("init_point").asText()).getHost());
            if (settings.autoReturn()) {
                System.out.println("  auto_return with http://localhost back_urls: accepted (stored as '"
                        + answer.path("auto_return").asText() + "')");
            }
        } else {
            System.out.println("  error: " + answer.path("error").asText() + " - " + answer.path("message").asText());
            if (settings.autoReturn()) {
                System.out.println("  auto_return with http://localhost back_urls: not accepted in this request");
            }
        }
    }
}
