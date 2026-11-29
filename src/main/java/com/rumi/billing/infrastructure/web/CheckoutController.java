package com.rumi.billing.infrastructure.web;

import com.rumi.billing.application.AdministratorContext;
import com.rumi.billing.application.CheckoutApplicationService;
import com.rumi.billing.application.CheckoutResult;
import com.rumi.billing.application.PaymentConfirmation;
import com.rumi.billing.infrastructure.web.dto.CheckoutResponse;
import com.rumi.billing.infrastructure.web.dto.ConfirmPaymentRequest;
import com.rumi.billing.infrastructure.web.dto.PaymentConfirmationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static com.rumi.billing.infrastructure.web.ApiDocumentation.FORBIDDEN_EXAMPLE;
import static com.rumi.billing.infrastructure.web.ApiDocumentation.GATEWAY_NOTE;
import static com.rumi.billing.infrastructure.web.ApiDocumentation.SUBSCRIPTION_NOT_FOUND_EXAMPLE;
import static com.rumi.billing.infrastructure.web.ApiDocumentation.UNAUTHORIZED_EXAMPLE;

/**
 * Online payment of a subscription through Mercado Pago Checkout Pro (US24). Billing never receives card data: the
 * frontend redirects the administrator to the checkout page, Mercado Pago sends the browser back to the frontend with
 * the payment id, and the frontend asks Billing to confirm it.
 */
@RestController
@RequestMapping("/api/v1/subscriptions/{subscriptionId}/checkout")
@Tag(name = "Checkout", description = "Online payment of a subscription with Mercado Pago Checkout Pro (US24)")
@ApiResponse(responseCode = "401", description = "The request did not come through the gateway with a valid token",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class),
                examples = @ExampleObject(value = UNAUTHORIZED_EXAMPLE)))
@ApiResponse(responseCode = "403", description = "The signed-in user is not an administrator",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class),
                examples = @ExampleObject(value = FORBIDDEN_EXAMPLE)))
@ApiResponse(responseCode = "404", description = "The subscription does not exist or its building is not in the "
        + "token of the administrator",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class),
                examples = @ExampleObject(value = SUBSCRIPTION_NOT_FOUND_EXAMPLE)))
@ApiResponse(responseCode = "502", description = "The payment provider refused the request of Billing "
        + "(misconfigured credentials)",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "503", description = "The payment provider did not answer; try again",
        content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                schema = @Schema(implementation = ProblemDetail.class)))
public class CheckoutController {

    static final String BUILDING_IDS_DESCRIPTION = "Buildings of the signed-in administrator (the buildingIds claim), "
            + "comma separated, set by the API gateway; clients do not send it";

    private final CheckoutApplicationService checkoutService;

    public CheckoutController(CheckoutApplicationService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @Operation(summary = "Create the checkout page to pay a subscription",
            description = "US24. Creates a Mercado Pago Checkout Pro preference with the price of the plan, taken "
                    + "from the database (the request has no body), in PEN, and returns the URL the frontend redirects "
                    + "to. Mercado Pago sends the browser back to <FRONTEND_BASE_URL>/building/<building id>/billing/"
                    + "result?status=...&payment_id=... An open checkout of the subscription is reused until it "
                    + "expires (200). Only an administrator of the building of the subscription can call it."
                    + GATEWAY_NOTE)
    @Parameter(name = CurrentAdministrator.BUILDING_ID_HEADER, in = ParameterIn.HEADER,
            description = BUILDING_IDS_DESCRIPTION, example = "3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b")
    @ApiResponse(responseCode = "201", description = "A checkout page was created",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = CheckoutResponse.class)))
    @ApiResponse(responseCode = "200", description = "The open checkout page of the subscription is reused",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = CheckoutResponse.class)))
    @ApiResponse(responseCode = "409", description = "The subscription is cancelled or replaced",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @GatewayHeaders
    @PostMapping
    public ResponseEntity<CheckoutResponse> createCheckout(
            @Parameter(hidden = true) @CurrentAdministrator AdministratorContext administrator,
            @PathVariable UUID subscriptionId
    ) {
        CheckoutResult result = checkoutService.createCheckout(administrator, subscriptionId);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(CheckoutResponse.from(result.checkout()));
    }

    @Operation(summary = "Confirm a payment when the administrator comes back from the checkout page",
            description = "US24. Reads the payment from Mercado Pago (the status of the return URL is not trusted), "
                    + "checks that it belongs to a checkout of this subscription with its amount and currency, and: "
                    + "approved activates or renews the subscription (200); rejected is recorded (200, status "
                    + "REJECTED); pending or in process stores nothing (202, confirm again later). The same payment id "
                    + "sent again answers the stored result and never renews twice." + GATEWAY_NOTE)
    @Parameter(name = CurrentAdministrator.BUILDING_ID_HEADER, in = ParameterIn.HEADER,
            description = BUILDING_IDS_DESCRIPTION, example = "3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b")
    @ApiResponse(responseCode = "200", description = "The payment was approved or rejected",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = PaymentConfirmationResponse.class)))
    @ApiResponse(responseCode = "202", description = "The payment is pending; nothing was stored",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = PaymentConfirmationResponse.class)))
    @ApiResponse(responseCode = "400", description = "The payment id is missing or malformed",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The payment does not match a checkout of this subscription "
            + "(reference, amount or currency), was refunded, or the subscription is cancelled or replaced",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The payment provider does not know the payment id",
            content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @GatewayHeaders
    @PostMapping("/confirm")
    public ResponseEntity<PaymentConfirmationResponse> confirm(
            @Parameter(hidden = true) @CurrentAdministrator AdministratorContext administrator,
            @PathVariable UUID subscriptionId,
            @Valid @RequestBody ConfirmPaymentRequest request
    ) {
        PaymentConfirmation confirmation = checkoutService.confirm(administrator, subscriptionId, request.paymentId());
        HttpStatus status = confirmation.outcome() == PaymentConfirmation.Outcome.PENDING
                ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(PaymentConfirmationResponse.from(confirmation));
    }
}
