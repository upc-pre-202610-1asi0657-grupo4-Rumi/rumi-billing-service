package com.rumi.billing.domain.service;

import java.util.Objects;

/**
 * The checkout page the provider created: its id (the preference of Mercado Pago) and the URL the buyer is sent to.
 */
public record CheckoutSession(String preferenceId, String checkoutUrl) {

    public CheckoutSession {
        if (preferenceId == null || preferenceId.isBlank()) {
            throw new IllegalArgumentException("Preference id is required");
        }
        Objects.requireNonNull(checkoutUrl, "Checkout URL is required");
    }
}
