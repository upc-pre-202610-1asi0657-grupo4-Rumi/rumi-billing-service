package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.CheckoutApplicationService;
import com.rumi.billing.application.PaymentConfirmation;
import com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * Webhook of Mercado Pago (US24). It covers the payments that are approved after the buyer left the checkout page
 * (pending to approved) and the buyers who close the tab before coming back to Rumi. The route is public in the API
 * gateway: instead of a token, every notification carries the x-signature of Mercado Pago, which is checked before
 * anything else. Billing then reads the payment from Mercado Pago (the body is never trusted) and confirms it with
 * the same idempotent rules as checkout/confirm.
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks/mercadopago")
@Tag(name = "Checkout", description = "Online payment of a subscription with Mercado Pago Checkout Pro (US24)")
public class MercadoPagoWebhookController {

    private static final Logger LOGGER = LoggerFactory.getLogger(MercadoPagoWebhookController.class);

    private final CheckoutApplicationService checkoutService;
    private final MercadoPagoWebhookSignature signature;

    public MercadoPagoWebhookController(CheckoutApplicationService checkoutService,
                                        MercadoPagoWebhookSignature signature) {
        this.checkoutService = checkoutService;
        this.signature = signature;
    }

    @Operation(summary = "Receive a payment notification of Mercado Pago",
            description = "US24. Public route (no token): the x-signature header is the HMAC-SHA256 of "
                    + "id:<data.id>;request-id:<x-request-id>;ts:<ts>; with the secret of the Webhooks section "
                    + "(MERCADOPAGO_WEBHOOK_SECRET). A missing, wrong or older than 5 minutes signature answers 401. "
                    + "A valid notification of type payment is read again from Mercado Pago and applied like "
                    + "checkout/confirm: approved activates or renews the subscription once, rejected is recorded, "
                    + "pending stores nothing. Notifications of other types, or payments that are not of a checkout "
                    + "of Rumi, are acknowledged with 200 and ignored.")
    @Parameter(name = "x-signature", in = ParameterIn.HEADER, required = true, example = "ts=1764570000,v1=6c1f...")
    @Parameter(name = "x-request-id", in = ParameterIn.HEADER, required = true,
            example = "bb56a2f1-6aae-46ac-982e-9dcd3581d08e")
    @ApiResponse(responseCode = "200", description = "Acknowledged (applied, already applied or ignored)")
    @ApiResponse(responseCode = "401", description = "The signature is missing, does not match or is too old",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "Mercado Pago does not know the payment id",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Mercado Pago did not answer; it retries the notification",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestParam(name = "data.id", required = false) String queryDataId,
            @RequestParam(name = "type", required = false) String queryType,
            @RequestHeader(name = "x-signature", required = false) String signatureHeader,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestBody(required = false) Notification body
    ) {
        String dataId = queryDataId != null ? queryDataId : Optional.ofNullable(body)
                .map(Notification::data).map(Notification.Data::id).orElse(null);
        MercadoPagoWebhookSignature.Result result = signature.verify(signatureHeader, requestId, dataId);
        if (result != MercadoPagoWebhookSignature.Result.VALID) {
            LOGGER.warn("Mercado Pago notification refused: signature {}", result);
            throw new InvalidWebhookSignatureException();
        }
        String type = queryType != null ? queryType : Optional.ofNullable(body).map(Notification::type).orElse(null);
        if (!"payment".equals(type)) {
            LOGGER.info("Mercado Pago notification of type {} ignored", type);
            return ResponseEntity.ok().build();
        }
        Optional<PaymentConfirmation> confirmation = checkoutService.confirmNotified(dataId);
        confirmation.ifPresent(applied -> LOGGER.info("Mercado Pago notification of payment {}: {}{}", dataId,
                applied.outcome(), applied.created() ? "" : " (already applied)"));
        return ResponseEntity.ok().build();
    }

    /** The body of a notification; only data.id and type are read, and the payment is read again from Mercado Pago. */
    public record Notification(String type, String action, Data data) {

        public record Data(String id) {
        }
    }
}
