package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.PaymentGatewayMisconfiguredException;
import com.rumi.billing.domain.service.PaymentGatewayUnavailableException;
import com.rumi.billing.domain.service.ProviderPayment;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Mercado Pago adapter against a local stub of its API (no network, no credentials).
 */
@ExtendWith(OutputCaptureExtension.class)
class MercadoPagoPaymentGatewayTest {

    private static final String TOKEN = "TEST-0000000000000000-000000-stub-token-never-real";
    private static final UUID CHECKOUT_ID = UUID.fromString("5c8e1d2a-3b4f-4a6c-9d7e-0f1a2b3c4d5e");
    private static final CheckoutRequest REQUEST = new CheckoutRequest(CHECKOUT_ID, "MONTHLY", "Rumi · Plan mensual",
            new Money(new BigDecimal("199.00"), "PEN"),
            "http://localhost:4200/building/3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b/billing/result",
            Instant.parse("2026-11-29T15:30:00Z"));

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> idempotencyKey = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private HttpServer server;
    private volatile int status;
    private volatile String responseBody;
    private volatile long delayMillis;

    @BeforeEach
    void startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            idempotencyKey.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            } catch (IOException clientGone) {
                // the client gave up (timeout test)
            }
        });
        server.start();
    }

    @AfterEach
    void stopStub() {
        server.stop(0);
    }

    @Test
    void createsThePreferenceWithThePriceOfBillingTheReferenceAndAnIdempotencyKey(CapturedOutput output)
            throws Exception {
        answer(201, "{\"id\":\"123-pref\",\"init_point\":\"https://www.mercadopago.com.pe/checkout/v1/redirect"
                + "?pref_id=123-pref\",\"sandbox_init_point\":\"https://sandbox.mercadopago.com.pe/checkout/v1/"
                + "redirect?pref_id=123-pref\"}");

        CheckoutSession session = gateway("sandbox", true).createCheckout(REQUEST);

        assertThat(session.preferenceId()).isEqualTo("123-pref");
        assertThat(session.checkoutUrl()).startsWith("https://sandbox.mercadopago.com.pe/");
        assertThat(method.get()).isEqualTo("POST");
        assertThat(path.get()).isEqualTo("/checkout/preferences");
        assertThat(authorization.get()).isEqualTo("Bearer " + TOKEN);
        assertThat(idempotencyKey.get()).isEqualTo(CHECKOUT_ID.toString());
        JsonNode body = objectMapper.readTree(requestBody.get());
        JsonNode item = body.path("items").get(0);
        assertThat(item.path("id").asText()).isEqualTo("MONTHLY");
        assertThat(item.path("title").asText()).isEqualTo("Rumi · Plan mensual");
        assertThat(item.path("quantity").asInt()).isEqualTo(1);
        assertThat(item.path("currency_id").asText()).isEqualTo("PEN");
        assertThat(item.path("unit_price").decimalValue()).isEqualByComparingTo("199.00");
        assertThat(body.path("external_reference").asText()).isEqualTo(CHECKOUT_ID.toString());
        assertThat(body.path("back_urls").path("success").asText()).isEqualTo(REQUEST.returnUrl());
        assertThat(body.path("back_urls").path("failure").asText()).isEqualTo(REQUEST.returnUrl());
        assertThat(body.path("back_urls").path("pending").asText()).isEqualTo(REQUEST.returnUrl());
        assertThat(body.path("auto_return").asText()).isEqualTo("approved");
        assertThat(body.path("expires").asBoolean()).isTrue();
        assertThat(body.path("expiration_date_to").asText()).isEqualTo("2026-11-29T10:30:00.000-05:00");
        assertThat(output.getAll()).as("the token never reaches the log").doesNotContain(TOKEN);
    }

    @Test
    void productionUsesTheInitPointAndAutoReturnCanBeTurnedOff() throws Exception {
        answer(201, "{\"id\":\"p\",\"init_point\":\"https://www.mercadopago.com.pe/x\","
                + "\"sandbox_init_point\":\"https://sandbox.mercadopago.com.pe/x\"}");

        CheckoutSession session = gateway("production", false).createCheckout(REQUEST);

        assertThat(session.checkoutUrl()).isEqualTo("https://www.mercadopago.com.pe/x");
        assertThat(objectMapper.readTree(requestBody.get()).has("auto_return")).isFalse();
    }

    @Test
    void readsAnApprovedPayment() {
        answer(200, "{\"id\":1234567890,\"status\":\"approved\",\"status_detail\":\"accredited\","
                + "\"transaction_amount\":199,\"currency_id\":\"PEN\",\"external_reference\":\"" + CHECKOUT_ID
                + "\",\"payment_method_id\":\"visa\",\"date_approved\":\"2026-11-29T10:05:00.000-05:00\"}");

        ProviderPayment payment = gateway("sandbox", true).findPayment("1234567890").orElseThrow();

        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/v1/payments/1234567890");
        assertThat(payment.id()).isEqualTo("1234567890");
        assertThat(payment.status()).isEqualTo(ProviderPayment.Status.APPROVED);
        assertThat(payment.amount()).isEqualByComparingTo("199.00");
        assertThat(payment.currency()).isEqualTo("PEN");
        assertThat(payment.externalReference()).isEqualTo(CHECKOUT_ID.toString());
        assertThat(payment.method()).isEqualTo("visa");
        assertThat(payment.approvedAt()).isEqualTo(Instant.parse("2026-11-29T15:05:00Z"));
    }

    @Test
    void mapsTheStatusesOfMercadoPago() {
        assertThat(MercadoPagoPaymentGateway.status("approved")).isEqualTo(ProviderPayment.Status.APPROVED);
        assertThat(MercadoPagoPaymentGateway.status("pending")).isEqualTo(ProviderPayment.Status.PENDING);
        assertThat(MercadoPagoPaymentGateway.status("in_process")).isEqualTo(ProviderPayment.Status.PENDING);
        assertThat(MercadoPagoPaymentGateway.status("authorized")).isEqualTo(ProviderPayment.Status.PENDING);
        assertThat(MercadoPagoPaymentGateway.status("rejected")).isEqualTo(ProviderPayment.Status.REJECTED);
        assertThat(MercadoPagoPaymentGateway.status("cancelled")).isEqualTo(ProviderPayment.Status.REJECTED);
        assertThat(MercadoPagoPaymentGateway.status("refunded")).isEqualTo(ProviderPayment.Status.OTHER);
        assertThat(MercadoPagoPaymentGateway.status("charged_back")).isEqualTo(ProviderPayment.Status.OTHER);
    }

    @Test
    void anUnknownPaymentIsEmpty() {
        answer(404, "{\"message\":\"Payment not found\",\"status\":404}");

        assertThat(gateway("sandbox", true).findPayment("999")).isEmpty();
    }

    @Test
    void aPaymentIdThatIsNotANumberIsNeverSentToMercadoPago() {
        answer(200, "{}");

        assertThat(gateway("sandbox", true).findPayment("../users/me")).isEmpty();
        assertThat(path.get()).isNull();
    }

    @Test
    void invalidCredentialsAreAMisconfiguration() {
        answer(401, "{\"message\":\"invalid access token\",\"status\":401}");
        MercadoPagoPaymentGateway gateway = gateway("sandbox", true);

        assertThatThrownBy(() -> gateway.createCheckout(REQUEST))
                .isInstanceOf(PaymentGatewayMisconfiguredException.class)
                .hasMessage("Mercado Pago did not create the preference (HTTP 401)");
        assertThatThrownBy(() -> gateway.findPayment("123"))
                .isInstanceOf(PaymentGatewayMisconfiguredException.class)
                .hasMessage("Mercado Pago did not return the payment (HTTP 401)");
    }

    @Test
    void throttlingAndServerErrorsAreUnavailable() {
        answer(429, "{}");
        assertThatThrownBy(() -> gateway("sandbox", true).createCheckout(REQUEST))
                .isInstanceOf(PaymentGatewayUnavailableException.class);
        answer(503, "{}");
        assertThatThrownBy(() -> gateway("sandbox", true).findPayment("123"))
                .isInstanceOf(PaymentGatewayUnavailableException.class);
    }

    @Test
    void noAnswerInTimeIsUnavailable() {
        answer(200, "{}");
        delayMillis = 1500;

        assertThatThrownBy(() -> gateway("sandbox", true).findPayment("123"))
                .isInstanceOf(PaymentGatewayUnavailableException.class)
                .hasMessage("Mercado Pago did not answer in time");
    }

    @Test
    void noConnectionIsUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        MercadoPagoPaymentGateway unreachable = new MercadoPagoPaymentGateway(new PaymentsProperties.MercadoPago(
                TOKEN, "http://127.0.0.1:" + closedPort, "sandbox", true, null, Duration.ofSeconds(1),
                Duration.ofSeconds(1)), objectMapper);

        assertThatThrownBy(() -> unreachable.createCheckout(REQUEST))
                .isInstanceOf(PaymentGatewayUnavailableException.class);
    }

    @Test
    void anAccessTokenIsRequiredAndNeverPrinted() {
        PaymentsProperties.MercadoPago withoutToken =
                new PaymentsProperties.MercadoPago(" ", null, null, true, null, null, null);

        assertThatThrownBy(() -> new MercadoPagoPaymentGateway(withoutToken, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MERCADOPAGO_ACCESS_TOKEN");
        assertThat(gateway("sandbox", true).toString()).doesNotContain(TOKEN).contains("accessToken=<set>");
    }

    private MercadoPagoPaymentGateway gateway(String checkoutUrl, boolean autoReturn) {
        return new MercadoPagoPaymentGateway(new PaymentsProperties.MercadoPago(TOKEN,
                "http://127.0.0.1:" + server.getAddress().getPort(), checkoutUrl, autoReturn, null,
                Duration.ofSeconds(2), Duration.ofSeconds(1)), objectMapper);
    }

    private void answer(int status, String body) {
        this.status = status;
        this.responseBody = body;
    }
}
