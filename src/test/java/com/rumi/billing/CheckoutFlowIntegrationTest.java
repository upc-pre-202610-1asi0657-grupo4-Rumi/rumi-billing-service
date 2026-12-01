package com.rumi.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The whole Checkout Pro flow on PostgreSQL with the fake provider: choose a plan, create the checkout, come back
 * with the payment id and confirm it twice (one renewal only). The old card endpoint is gone and no table has a
 * column for card data.
 * <p>
 * The clock is fixed at an instant with nanoseconds, as Instant.now() gives on Linux: PostgreSQL keeps microseconds
 * (the driver rounds), so an instant stored without truncating comes back different from the one Billing answered
 * first, on any operating system.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresTestContainer.class, CheckoutFlowIntegrationTest.ClockWithNanoseconds.class})
class CheckoutFlowIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-11-29T07:42:06.122094500Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockWithNanoseconds {

        @Bean
        @Primary
        Clock clockWithNanoseconds() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final UUID ownerId = UUID.randomUUID();
    private final UUID buildingId = UUID.randomUUID();

    @Test
    void anAdministratorPaysThroughTheCheckoutAndTheSamePaymentRenewsOnce() throws Exception {
        String subscriptionId = send(post("/api/v1/subscriptions").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "buildingId", buildingId.toString(), "planCode", "MONTHLY"))), 201)
                .path("id").asText();

        JsonNode checkout = send(post("/api/v1/subscriptions/" + subscriptionId + "/checkout"), 201);
        assertThat(checkout.path("amount").decimalValue()).isEqualByComparingTo("199.00");
        assertThat(checkout.path("currency").asText()).isEqualTo("PEN");
        String checkoutUrl = checkout.path("checkoutUrl").asText();
        assertThat(checkoutUrl).startsWith("http://localhost:4200/building/" + buildingId + "/billing/result?");
        assertThat(send(post("/api/v1/subscriptions/" + subscriptionId + "/checkout"), 200).path("checkoutId").asText())
                .as("the open checkout is reused").isEqualTo(checkout.path("checkoutId").asText());

        String paymentId = UriComponentsBuilder.fromUriString(checkoutUrl).build().getQueryParams()
                .getFirst("payment_id");
        JsonNode confirmed = send(confirm(subscriptionId, paymentId), 200);
        assertThat(confirmed.path("status").asText()).isEqualTo("APPROVED");
        assertThat(confirmed.path("payment").path("provider").asText()).isEqualTo("FAKE");
        assertThat(confirmed.path("payment").path("providerPaymentId").asText()).isEqualTo(paymentId);
        assertThat(confirmed.path("subscription").path("status").asText()).isEqualTo("ACTIVE");
        Instant expiresAt = Instant.parse(confirmed.path("subscription").path("expiresAt").asText());

        JsonNode again = send(confirm(subscriptionId, paymentId), 200);
        assertThat(Instant.parse(again.path("subscription").path("expiresAt").asText()))
                .as("the stored expiry is the one answered first").isEqualTo(expiresAt)
                .isEqualTo(Instant.parse("2026-12-29T07:42:06Z"));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM payments WHERE subscription_id = ?::uuid",
                Integer.class, subscriptionId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM checkouts WHERE id = ?::uuid", String.class,
                checkout.path("checkoutId").asText())).isEqualTo("PAID");
        assertThat(send(get("/api/v1/subscriptions/" + subscriptionId + "/payments"), 200))
                .singleElement().satisfies(payment -> assertThat(payment.has("cardLast4")).isFalse());
        // T10b: each change was stored in the outbox in its own transaction, once.
        assertThat(jdbcTemplate.queryForList("SELECT event_type || ' ' || (payload ->> 'status') FROM outbox_events"
                + " WHERE aggregate_id = ?::uuid", String.class, subscriptionId))
                .containsExactlyInAnyOrder("SubscriptionChanged PENDING_PAYMENT", "PaymentRecorded APPROVED",
                        "SubscriptionChanged ACTIVE");
    }

    @Test
    void theCardEndpointIsGoneAndNoColumnCanHoldCardData() throws Exception {
        MockHttpServletResponse response = mockMvc.perform(withGatewayHeaders(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON).content("{}")))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isIn(404, 405);

        List<String> columns = jdbcTemplate.queryForList("""
                SELECT table_name || '.' || column_name FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND (column_name LIKE '%card%' OR column_name LIKE '%cvv%' OR column_name LIKE '%last4%'
                       OR column_name LIKE '%holder%' OR column_name LIKE '%pan%')""", String.class);
        assertThat(columns).isEmpty();
    }

    @Test
    void anotherAdministratorCannotPayTheSubscription() throws Exception {
        String subscriptionId = send(post("/api/v1/subscriptions").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "buildingId", buildingId.toString(), "planCode", "ANNUAL"))), 201)
                .path("id").asText();

        MockHttpServletResponse response = mockMvc.perform(
                        post("/api/v1/subscriptions/" + subscriptionId + "/checkout")
                        .header("X-User-Id", UUID.randomUUID().toString()).header("X-Role", "ADMINISTRATOR")
                        .header("X-Building-Id", UUID.randomUUID().toString()))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
    }

    private MockHttpServletRequestBuilder confirm(String subscriptionId, String paymentId) throws Exception {
        return post("/api/v1/subscriptions/" + subscriptionId + "/checkout/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("paymentId", paymentId)));
    }

    private JsonNode send(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(withGatewayHeaders(request)).andReturn().getResponse();
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(body).isEqualTo(expectedStatus);
        return objectMapper.readTree(body);
    }

    private MockHttpServletRequestBuilder withGatewayHeaders(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", ownerId.toString()).header("X-Role", "ADMINISTRATOR")
                .header("X-Building-Id", buildingId.toString());
    }
}
