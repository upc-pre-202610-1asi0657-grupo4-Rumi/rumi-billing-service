package com.rumi.billing.infrastructure.web;

/** A Mercado Pago notification without a valid x-signature (missing, wrong, too old, or no secret configured). */
public class InvalidWebhookSignatureException extends RuntimeException {

    public InvalidWebhookSignatureException() {
        super("The notification signature is not valid");
    }
}
