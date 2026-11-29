package com.rumi.billing.application;

/**
 * The payment provider does not know the payment id sent by the frontend.
 */
public class ProviderPaymentNotFoundException extends RuntimeException {

    public ProviderPaymentNotFoundException() {
        super("The payment provider does not know this payment.");
    }
}
