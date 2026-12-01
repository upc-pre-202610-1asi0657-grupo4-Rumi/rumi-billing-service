package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.CheckoutApplicationService;
import com.rumi.billing.application.ProviderPaymentNotFoundException;
import com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MercadoPagoWebhookController.class)
@Import(MercadoPagoWebhookControllerTest.Signature.class)
class MercadoPagoWebhookControllerTest {

    private static final String WEBHOOK = "/api/v1/payments/webhooks/mercadopago";
    private static final Instant NOW = Instant.parse("2026-12-01T07:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String REQUEST_ID = "bb56a2f1-6aae-46ac-982e-9dcd3581d08e";
    private static final MercadoPagoWebhookSignature SIGNATURE =
            new MercadoPagoWebhookSignature("test-webhook-secret", Duration.ofMinutes(5),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @TestConfiguration(proxyBeanMethods = false)
    static class Signature {

        @Bean
        MercadoPagoWebhookSignature mercadoPagoWebhookSignature() {
            return SIGNATURE;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CheckoutApplicationService checkoutService;

    @Test
    void aSignedPaymentNotificationIsAppliedWithoutAToken() throws Exception {
        when(checkoutService.confirmNotified("123456")).thenReturn(Optional.empty());

        mockMvc.perform(signed(notification("123456", "payment"), "123456"))
                .andExpect(status().isOk());

        verify(checkoutService).confirmNotified("123456");
    }

    @Test
    void theDataIdOfTheBodyIsUsedWhenTheQueryHasNone() throws Exception {
        when(checkoutService.confirmNotified("123456")).thenReturn(Optional.empty());

        mockMvc.perform(post(WEBHOOK)
                        .header("x-signature", "ts=" + TS + ",v1=" + SIGNATURE.sign(REQUEST_ID, "123456", TS))
                        .header("x-request-id", REQUEST_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"payment.updated\",\"type\":\"payment\",\"data\":{\"id\":\"123456\"}}"))
                .andExpect(status().isOk());

        verify(checkoutService).confirmNotified("123456");
    }

    @Test
    void aNotificationWithoutAValidSignatureIsRefusedWith401() throws Exception {
        mockMvc.perform(notification("123456", "payment"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The notification signature is not valid"));
        mockMvc.perform(notification("123456", "payment")
                        .header("x-signature", "ts=" + TS + ",v1=" + "0".repeat(64))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isUnauthorized());
        String old = String.valueOf(NOW.minus(Duration.ofMinutes(10)).getEpochSecond());
        mockMvc.perform(notification("123456", "payment")
                        .header("x-signature", "ts=" + old + ",v1=" + SIGNATURE.sign(REQUEST_ID, "123456", old))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isUnauthorized()); // a replayed notification

        verifyNoInteractions(checkoutService);
    }

    @Test
    void aSignatureOfAnotherPaymentDoesNotAuthorizeThisOne() throws Exception {
        mockMvc.perform(signed(notification("999999", "payment"), "123456"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(checkoutService);
    }

    @Test
    void aSignedNotificationOfAnotherTypeIsAcknowledgedAndIgnored() throws Exception {
        mockMvc.perform(signed(notification("123456", "merchant_order"), "123456"))
                .andExpect(status().isOk());

        verifyNoInteractions(checkoutService);
    }

    @Test
    void aPaymentThatMercadoPagoDoesNotKnowAnswers422() throws Exception {
        when(checkoutService.confirmNotified("123456")).thenThrow(new ProviderPaymentNotFoundException());

        mockMvc.perform(signed(notification("123456", "payment"), "123456"))
                .andExpect(status().isUnprocessableEntity());
    }

    private static MockHttpServletRequestBuilder notification(String dataId, String type) {
        return post(WEBHOOK).queryParam("data.id", dataId).queryParam("type", type)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"" + type + "\",\"data\":{\"id\":\"" + dataId + "\"}}");
    }

    private static MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder request, String signedDataId) {
        return request.header("x-signature", "ts=" + TS + ",v1=" + SIGNATURE.sign(REQUEST_ID, signedDataId, TS))
                .header("x-request-id", REQUEST_ID);
    }
}
