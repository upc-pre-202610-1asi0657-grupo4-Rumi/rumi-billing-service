package com.rumi.billing.application;

/** The requested correction does not fit the subscription's current lifecycle state. */
public class SubscriptionCorrectionConflictException extends RuntimeException {

    public SubscriptionCorrectionConflictException(String message) {
        super(message);
    }
}
