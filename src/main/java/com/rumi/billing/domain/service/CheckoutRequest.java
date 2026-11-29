package com.rumi.billing.domain.service;

import com.rumi.billing.domain.model.Money;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What the checkout page charges. {@code checkoutId} is the external reference that ties the payment back to the
 * subscription, and the idempotency key of the request. {@code returnUrl} is the page of the frontend the buyer comes
 * back to; {@code expiresAt} is when the page stops accepting payments.
 */
public record CheckoutRequest(UUID checkoutId, String itemCode, String itemTitle, Money amount, String returnUrl,
                              Instant expiresAt) {

    public CheckoutRequest {
        Objects.requireNonNull(checkoutId, "Checkout id is required");
        Objects.requireNonNull(itemCode, "Item code is required");
        Objects.requireNonNull(itemTitle, "Item title is required");
        Objects.requireNonNull(amount, "Amount is required");
        Objects.requireNonNull(returnUrl, "Return URL is required");
        Objects.requireNonNull(expiresAt, "Expiry is required");
    }
}
