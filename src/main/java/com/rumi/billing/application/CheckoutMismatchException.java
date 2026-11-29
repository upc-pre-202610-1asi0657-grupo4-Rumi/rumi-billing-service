package com.rumi.billing.application;

/**
 * The payment the provider reports does not match a checkout of the subscription: another external reference, another
 * amount or another currency. Nothing is activated.
 */
public class CheckoutMismatchException extends RuntimeException {

    public CheckoutMismatchException() {
        super("The payment does not match a checkout of this subscription.");
    }
}
