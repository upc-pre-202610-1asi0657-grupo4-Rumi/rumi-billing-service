package com.rumi.billing.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A checkout page created at the payment provider for one payment of a {@link Subscription}. Its id is the external
 * reference sent to the provider, so a payment the provider reports can be tied back to this checkout, and its amount
 * is the price of the plan when the checkout was created: the confirmation checks the payment against it. It is OPEN
 * until a payment of it is approved (PAID); an open checkout is reused until it expires.
 */
public final class Checkout {

    public enum Status { OPEN, PAID }

    private final UUID id;
    private final UUID subscriptionId;
    private final PaymentProvider provider;
    private final String preferenceId;
    private final String checkoutUrl;
    private final Money amount;
    private final Instant createdAt;
    private final Instant expiresAt;
    private Status status;

    @SuppressWarnings("java:S107")
    public Checkout(UUID id, UUID subscriptionId, PaymentProvider provider, String preferenceId, String checkoutUrl,
                    Money amount, Status status, Instant createdAt, Instant expiresAt) {
        this.id = Objects.requireNonNull(id, "Checkout id is required");
        this.subscriptionId = Objects.requireNonNull(subscriptionId, "Subscription id is required");
        this.provider = Objects.requireNonNull(provider, "Provider is required");
        this.preferenceId = Objects.requireNonNull(preferenceId, "Preference id is required");
        this.checkoutUrl = Objects.requireNonNull(checkoutUrl, "Checkout URL is required");
        this.amount = Objects.requireNonNull(amount, "Amount is required");
        this.status = Objects.requireNonNull(status, "Status is required");
        this.createdAt = Objects.requireNonNull(createdAt, "Creation time is required");
        this.expiresAt = Objects.requireNonNull(expiresAt, "Expiry is required");
    }

    public static Checkout open(UUID id, UUID subscriptionId, PaymentProvider provider, String preferenceId,
                                String checkoutUrl, Money amount, Instant createdAt, Instant expiresAt) {
        return new Checkout(id, subscriptionId, provider, preferenceId, checkoutUrl, amount, Status.OPEN, createdAt,
                expiresAt);
    }

    /** Whether it can still take a payment through the given provider, so that it is reused. */
    public boolean isReusableAt(Instant now, PaymentProvider currentProvider) {
        return status == Status.OPEN && provider == currentProvider && now.isBefore(expiresAt);
    }

    public boolean belongsTo(UUID subscriptionId) {
        return this.subscriptionId.equals(subscriptionId);
    }

    public void markPaid() {
        status = Status.PAID;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public PaymentProvider getProvider() {
        return provider;
    }

    public String getPreferenceId() {
        return preferenceId;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public Money getAmount() {
        return amount;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
