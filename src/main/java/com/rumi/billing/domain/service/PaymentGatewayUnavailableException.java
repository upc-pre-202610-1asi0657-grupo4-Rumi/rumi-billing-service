package com.rumi.billing.domain.service;

/**
 * The payment provider did not answer, answered too late or answered with an error that retrying can fix (429, 5xx).
 * The message never holds credentials.
 */
public class PaymentGatewayUnavailableException extends RuntimeException {

    public PaymentGatewayUnavailableException(String message) {
        super(message);
    }
}
