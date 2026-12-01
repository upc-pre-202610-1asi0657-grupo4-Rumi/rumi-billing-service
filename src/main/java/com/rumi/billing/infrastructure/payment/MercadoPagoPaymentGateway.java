package com.rumi.billing.infrastructure.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.service.CheckoutRequest;
import com.rumi.billing.domain.service.CheckoutSession;
import com.rumi.billing.domain.service.PaymentGateway;
import com.rumi.billing.domain.service.PaymentGatewayMisconfiguredException;
import com.rumi.billing.domain.service.PaymentGatewayUnavailableException;
import com.rumi.billing.domain.service.ProviderPayment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * PaymentGateway over the REST API of Mercado Pago Checkout Pro (rumi.payments.provider=mercadopago). It uses
 * RestClient instead of the official SDK: the SDK keeps the access token in a static global and brings its own HTTP
 * client, while two calls are enough here and RestClient gives explicit timeouts and a base URL that tests point to
 * a stub.
 * <ul>
 *   <li>{@code POST /checkout/preferences} with {@code X-Idempotency-Key} = the checkout id, so a retry never creates
 *       two preferences. The price comes from Billing, in PEN; {@code external_reference} is the checkout id.</li>
 *   <li>{@code GET /v1/payments/{id}} to read a payment back.</li>
 * </ul>
 * 401 and 403 (and 400) mean misconfigured; 429, 5xx and no answer mean unavailable. The access token, the
 * Authorization header and the bodies are never logged: only the status, the preference id and the payment id.
 */
public class MercadoPagoPaymentGateway implements PaymentGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(MercadoPagoPaymentGateway.class);
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter MP_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");
    private static final Pattern PAYMENT_ID = Pattern.compile("[0-9]{1,20}");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final PaymentsProperties.MercadoPago settings;

    public MercadoPagoPaymentGateway(PaymentsProperties.MercadoPago settings, ObjectMapper objectMapper) {
        if (settings.accessToken() == null || settings.accessToken().isBlank()) {
            throw new IllegalStateException(
                    "rumi.payments.provider=mercadopago needs MERCADOPAGO_ACCESS_TOKEN (the access token of the seller)");
        }
        if (!"sandbox".equals(settings.checkoutUrl()) && !"production".equals(settings.checkoutUrl())) {
            throw new IllegalStateException("rumi.payments.mercadopago.checkout-url must be sandbox or production");
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(settings.connectTimeout()).build());
        requestFactory.setReadTimeout(settings.readTimeout());
        this.restClient = RestClient.builder()
                .baseUrl(settings.baseUrl())
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + settings.accessToken().trim())
                .build();
        this.objectMapper = objectMapper;
        this.settings = settings;
    }

    @Override
    public PaymentProvider provider() {
        return PaymentProvider.MERCADOPAGO;
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        String body = preference(request);
        JsonNode created = call("create preference for checkout " + request.checkoutId(), () -> restClient.post()
                .uri("/checkout/preferences")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Idempotency-Key", request.checkoutId().toString())
                .body(body)
                .exchange((httpRequest, response) -> answer(response.getStatusCode(), response.getBody(),
                        "Mercado Pago did not create the preference")));
        String preferenceId = created.path("id").asText("");
        String url = created.path("sandbox".equals(settings.checkoutUrl()) ? "sandbox_init_point" : "init_point")
                .asText("");
        if (preferenceId.isBlank() || url.isBlank()) {
            throw new PaymentGatewayMisconfiguredException("Mercado Pago answered a preference without id or URL");
        }
        LOGGER.info("Mercado Pago preference {} created for checkout {}", preferenceId, request.checkoutId());
        return new CheckoutSession(preferenceId, url);
    }

    @Override
    public Optional<ProviderPayment> findPayment(String providerPaymentId) {
        if (!PAYMENT_ID.matcher(providerPaymentId).matches()) {
            return Optional.empty();
        }
        JsonNode payment = call("read payment " + providerPaymentId, () -> restClient.get()
                .uri("/v1/payments/{id}", providerPaymentId)
                .exchange((httpRequest, response) -> response.getStatusCode().value() == 404
                        ? null
                        : answer(response.getStatusCode(), response.getBody(), "Mercado Pago did not return the payment")));
        if (payment == null) {
            return Optional.empty();
        }
        return Optional.of(new ProviderPayment(
                payment.path("id").asText(providerPaymentId),
                status(payment.path("status").asText("")),
                payment.hasNonNull("transaction_amount") ? payment.get("transaction_amount").decimalValue() : null,
                payment.path("currency_id").asText(null),
                payment.path("external_reference").asText(null),
                payment.path("payment_method_id").asText(null),
                instant(payment.path("date_approved").asText(null))));
    }

    String preference(CheckoutRequest request) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode item = root.putArray("items").addObject();
        item.put("id", request.itemCode());
        item.put("title", request.itemTitle());
        item.put("quantity", 1);
        item.put("currency_id", request.amount().currency());
        item.put("unit_price", request.amount().amount());
        root.put("external_reference", request.checkoutId().toString());
        ObjectNode backUrls = root.putObject("back_urls");
        backUrls.put("success", request.returnUrl());
        backUrls.put("failure", request.returnUrl());
        backUrls.put("pending", request.returnUrl());
        if (Boolean.TRUE.equals(settings.autoReturn())) {
            root.put("auto_return", "approved");
        }
        root.put("statement_descriptor", settings.statementDescriptor());
        root.put("expires", true);
        root.put("expiration_date_to", MP_DATE.format(request.expiresAt().atZone(LIMA)));
        try {
            return objectMapper.writeValueAsString(root);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot write the preference", exception);
        }
    }

    private JsonNode answer(HttpStatusCode status, InputStream body, String failure) throws IOException {
        int code = status.value();
        if (status.is2xxSuccessful()) {
            return objectMapper.readTree(body);
        }
        String reason = failure + " (HTTP " + code + ")";
        if (code == 429 || status.is5xxServerError()) {
            throw new PaymentGatewayUnavailableException(reason);
        }
        throw new PaymentGatewayMisconfiguredException(reason);
    }

    private JsonNode call(String action, java.util.function.Supplier<JsonNode> request) {
        try {
            return request.get();
        } catch (ResourceAccessException noAnswer) {
            LOGGER.warn("Mercado Pago did not answer to {} ({})", action, noAnswer.getClass().getSimpleName());
            throw new PaymentGatewayUnavailableException("Mercado Pago did not answer in time");
        } catch (PaymentGatewayUnavailableException | PaymentGatewayMisconfiguredException failure) {
            LOGGER.warn("Mercado Pago refused to {}: {}", action, failure.getMessage());
            throw failure;
        }
    }

    static ProviderPayment.Status status(String status) {
        return switch (status) {
            case "approved" -> ProviderPayment.Status.APPROVED;
            case "pending", "in_process", "authorized" -> ProviderPayment.Status.PENDING;
            case "rejected", "cancelled" -> ProviderPayment.Status.REJECTED;
            default -> ProviderPayment.Status.OTHER;
        };
    }

    private static Instant instant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException notAnInstant) {
            return null;
        }
    }

    /** Never prints the token. */
    @Override
    public String toString() {
        return "MercadoPagoPaymentGateway[" + settings + "]";
    }
}
