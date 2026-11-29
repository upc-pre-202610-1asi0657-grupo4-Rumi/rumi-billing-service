package com.rumi.billing.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(name = "ConfirmPaymentRequest",
        description = "The payment id the provider put in the return URL (payment_id). The status of that URL is not "
                + "trusted: Billing reads the payment from the provider")
public record ConfirmPaymentRequest(
        @Schema(description = "payment_id of the return URL", example = "1325438765")
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "must be a payment id of the provider")
        String paymentId
) {
}
