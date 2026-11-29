package com.rumi.billing.infrastructure.web.dto;

import com.rumi.billing.domain.model.Checkout;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "CheckoutResponse", description = "The checkout page where the administrator pays the subscription")
public record CheckoutResponse(
        @Schema(description = "Id of the checkout; Mercado Pago returns it as external_reference",
                example = "5c8e1d2a-3b4f-4a6c-9d7e-0f1a2b3c4d5e")
        UUID checkoutId,
        @Schema(description = "Page of the payment provider; the frontend redirects the browser to it",
                example = "https://sandbox.mercadopago.com.pe/checkout/v1/redirect?pref_id=123456789-abcd")
        String checkoutUrl,
        @Schema(description = "Price of the plan, IGV included, taken from the database", example = "199.00")
        BigDecimal amount,
        @Schema(description = "ISO 4217 currency", example = "PEN")
        String currency,
        @Schema(description = "When the page stops accepting payments", example = "2026-11-29T15:30:00Z")
        Instant expiresAt
) {

    public static CheckoutResponse from(Checkout checkout) {
        return new CheckoutResponse(checkout.getId(), checkout.getCheckoutUrl(), checkout.getAmount().amount(),
                checkout.getAmount().currency(), checkout.getExpiresAt());
    }
}
