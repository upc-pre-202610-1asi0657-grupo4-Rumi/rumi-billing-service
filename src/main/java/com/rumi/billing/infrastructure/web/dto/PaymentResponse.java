package com.rumi.billing.infrastructure.web.dto;

import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "PaymentResponse", description = "A payment confirmed by the provider. There is no card data")
public record PaymentResponse(
        @Schema(description = "Id of the payment in Billing", example = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f")
        UUID id,
        @Schema(description = "Id of the subscription paid", example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID subscriptionId,
        @Schema(description = "Amount paid, IGV included", example = "199.00")
        BigDecimal amount,
        @Schema(description = "ISO 4217 currency", example = "PEN")
        String currency,
        @Schema(description = "Outcome reported by the provider", example = "APPROVED")
        PaymentStatus status,
        @Schema(description = "Who took the payment", example = "MERCADOPAGO")
        PaymentProvider provider,
        @Schema(description = "Id of the payment at the provider", example = "1325438765")
        String providerPaymentId,
        @Schema(description = "Payment method reported by the provider, if any", example = "visa", nullable = true)
        String paymentMethod,
        @Schema(description = "When Billing confirmed the payment", example = "2026-11-21T15:05:00Z")
        Instant paidAt
) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getSubscriptionId(), payment.getAmount().amount(),
                payment.getAmount().currency(), payment.getStatus(), payment.getProvider(),
                payment.getProviderPaymentId(), payment.getMethod().orElse(null), payment.getCreatedAt());
    }
}
