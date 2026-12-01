package com.rumi.billing.infrastructure.web;

/** Raised when the gateway's identity headers do not represent platform staff. */
public class NotPlatformActorException extends RuntimeException {

    public NotPlatformActorException() {
        super("Only platform administrators and support can access these subscriptions.");
    }
}
