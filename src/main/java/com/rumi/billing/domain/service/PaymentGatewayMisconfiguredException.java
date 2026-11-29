package com.rumi.billing.domain.service;

/**
 * The payment provider refused the request of Billing (invalid credentials, forbidden, invalid payload): retrying
 * does not help until the configuration is fixed. The message never holds credentials.
 */
public class PaymentGatewayMisconfiguredException extends RuntimeException {

    public PaymentGatewayMisconfiguredException(String message) {
        super(message);
    }
}
