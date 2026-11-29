package com.rumi.billing.application;

import com.rumi.billing.domain.model.Checkout;

/**
 * The checkout page of a subscription and whether it was created now or an open one was reused.
 */
public record CheckoutResult(Checkout checkout, boolean created) {
}
