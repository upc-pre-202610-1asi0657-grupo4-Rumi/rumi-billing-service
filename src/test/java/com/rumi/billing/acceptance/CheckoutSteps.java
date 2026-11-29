package com.rumi.billing.acceptance;

import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Steps of US24 with the fake provider (the default of the tests): its checkout URL goes straight back to the
 * frontend with the payment id, which the administrator then confirms. fake-rejected-... and fake-pending-... play
 * a payment rejected or still pending at the provider.
 */
public class CheckoutSteps {

    @Autowired
    private ApiClient api;

    @Autowired
    private ScenarioState state;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @When("{string} opens the checkout of the subscription")
    public void opensTheCheckout(String user) throws Exception {
        api.post(checkoutPath(), Map.of(), state.headersOf(user));
        if (api.response().getStatus() / 100 == 2) {
            String url = api.body().path("checkoutUrl").asText();
            state.paymentIdReturned(UriComponentsBuilder.fromUriString(url).build().getQueryParams()
                    .getFirst("payment_id"));
        }
    }

    @When("{string} comes back from the checkout and confirms the payment")
    public void confirmsThePayment(String user) throws Exception {
        confirm(user, state.lastPaymentId());
    }

    @When("{string} comes back with a payment {string} at the provider")
    public void comesBackWithAPayment(String user, String outcome) throws Exception {
        String approved = state.lastPaymentId();
        String prefix = switch (outcome) {
            case "rejected" -> "fake-rejected-";
            case "pending" -> "fake-pending-";
            default -> throw new IllegalArgumentException("Unknown outcome " + outcome);
        };
        confirm(user, prefix + approved.substring("fake-".length()));
    }

    @Given("{string} paid the subscription through the checkout")
    public void paidTheSubscription(String user) throws Exception {
        opensTheCheckout(user);
        assertThat(api.response().getStatus() / 100).as(api.responseText()).isEqualTo(2);
        confirmsThePayment(user);
        assertThat(api.response().getStatus()).as(api.responseText()).isEqualTo(200);
        assertThat(api.body().path("status").asText()).isEqualTo("APPROVED");
    }

    @Given("{string} had a payment rejected at the provider")
    public void hadAPaymentRejected(String user) throws Exception {
        opensTheCheckout(user);
        comesBackWithAPayment(user, "rejected");
        assertThat(api.response().getStatus()).as(api.responseText()).isEqualTo(200);
    }

    @Then("the checkout charges {string} PEN and returns to the billing page of the building {string}")
    public void theCheckoutCharges(String amount, String building) throws Exception {
        assertThat(api.body().path("amount").decimalValue()).isEqualByComparingTo(amount);
        assertThat(api.body().path("currency").asText()).isEqualTo("PEN");
        assertThat(api.body().path("checkoutUrl").asText())
                .startsWith("http://localhost:4200/building/" + state.building(building) + "/billing/result?");
    }

    @And("the confirmation is {string} and the subscription is {string} until {string}")
    public void theConfirmationIs(String outcome, String status, String expiresAt) throws Exception {
        assertThat(api.body().path("status").asText()).isEqualTo(outcome);
        assertThat(api.body().path("subscription").path("status").asText()).isEqualTo(status);
        assertThat(api.body().path("subscription").path("expiresAt").asText()).isEqualTo(expiresAt);
    }

    @And("the confirmation is {string} and the subscription is {string}")
    public void theConfirmationIsWithoutExpiry(String outcome, String status) throws Exception {
        assertThat(api.body().path("status").asText()).isEqualTo(outcome);
        assertThat(api.body().path("subscription").path("status").asText()).isEqualTo(status);
    }

    @And("the subscription has {int} payment(s)")
    public void theSubscriptionHasPayments(int count) {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM payments WHERE subscription_id = ?",
                Integer.class, state.subscriptionId())).isEqualTo(count);
    }

    @And("the response has no card data")
    public void theResponseHasNoCardData() throws Exception {
        assertThat(api.responseText()).doesNotContain("cardBrand").doesNotContain("cardLast4")
                .doesNotContain("cvv");
    }

    private void confirm(String user, String paymentId) throws Exception {
        api.post(checkoutPath() + "/confirm", Map.of("paymentId", paymentId), state.headersOf(user));
    }

    private String checkoutPath() {
        return "/api/v1/subscriptions/" + state.subscriptionId() + "/checkout";
    }
}
