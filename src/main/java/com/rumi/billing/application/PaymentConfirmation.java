package com.rumi.billing.application;

import com.rumi.billing.domain.model.Payment;

import java.util.Optional;

/**
 * What the confirmation of a payment found: APPROVED (the subscription is active), REJECTED (recorded, nothing else
 * changed) or PENDING (nothing stored yet; confirm again later). {@code payment} is empty only when PENDING;
 * {@code created} is false when the same payment had already been confirmed.
 */
public record PaymentConfirmation(Outcome outcome, Optional<Payment> payment, SubscriptionDetails subscription,
                                  boolean created) {

    public enum Outcome { APPROVED, REJECTED, PENDING }
}
