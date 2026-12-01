package com.rumi.billing.application;

/** A platform support account may read subscriptions but cannot correct them. */
public class PlatformAdminRequiredException extends RuntimeException {

    public PlatformAdminRequiredException() {
        super("Only a platform administrator can correct subscriptions.");
    }
}
