package com.rumi.billing.infrastructure.web.dto;

import com.rumi.billing.application.PaymentConfirmation;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PaymentConfirmationResponse",
        description = "What Billing found when it read the payment from the provider")
public record PaymentConfirmationResponse(
        @Schema(description = "APPROVED: the subscription is active; REJECTED: recorded, nothing else changed; "
                + "PENDING: not stored yet, confirm again later", example = "APPROVED")
        PaymentConfirmation.Outcome status,
        @Schema(description = "The stored payment; null when PENDING", nullable = true)
        PaymentResponse payment,
        @Schema(description = "The subscription after the payment")
        SubscriptionResponse subscription
) {

    public static PaymentConfirmationResponse from(PaymentConfirmation confirmation) {
        return new PaymentConfirmationResponse(confirmation.outcome(),
                confirmation.payment().map(PaymentResponse::from).orElse(null),
                SubscriptionResponse.from(confirmation.subscription()));
    }
}
