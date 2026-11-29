package com.rumi.billing.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * One payment of a {@link Subscription}, which is its aggregate root (US24), as the provider confirmed it. Billing
 * never receives card data: the buyer pays on the checkout page of the provider (Mercado Pago Checkout Pro), and this
 * class keeps only the provider, its payment id (unique per provider, which makes the confirmation idempotent) and
 * the payment method it reports ({@code visa}, {@code yape}...).
 */
public final class Payment {

    public static final int MAX_PROVIDER_PAYMENT_ID_LENGTH = 64;
    public static final int MAX_METHOD_LENGTH = 30;

    private final UUID id;
    private final UUID subscriptionId;
    private final Money amount;
    private final PaymentStatus status;
    private final PaymentProvider provider;
    private final String providerPaymentId;
    private final String method;
    private final Instant createdAt;

    public Payment(UUID id, UUID subscriptionId, Money amount, PaymentStatus status, PaymentProvider provider,
                   String providerPaymentId, String method, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "Payment id is required");
        this.subscriptionId = Objects.requireNonNull(subscriptionId, "Payment subscription id is required");
        this.amount = Objects.requireNonNull(amount, "Payment amount is required");
        this.status = Objects.requireNonNull(status, "Payment status is required");
        this.provider = Objects.requireNonNull(provider, "Payment provider is required");
        this.providerPaymentId = requireProviderPaymentId(providerPaymentId);
        this.method = method == null || method.isBlank() ? null
                : method.length() > MAX_METHOD_LENGTH ? method.substring(0, MAX_METHOD_LENGTH) : method;
        this.createdAt = Objects.requireNonNull(createdAt, "Payment time is required");
    }

    public static Payment approved(UUID id, UUID subscriptionId, Money amount, PaymentProvider provider,
                                   String providerPaymentId, String method, Instant createdAt) {
        return new Payment(id, subscriptionId, amount, PaymentStatus.APPROVED, provider, providerPaymentId, method,
                createdAt);
    }

    public static Payment rejected(UUID id, UUID subscriptionId, Money amount, PaymentProvider provider,
                                   String providerPaymentId, String method, Instant createdAt) {
        return new Payment(id, subscriptionId, amount, PaymentStatus.REJECTED, provider, providerPaymentId, method,
                createdAt);
    }

    public boolean isApproved() {
        return status == PaymentStatus.APPROVED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public Money getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public PaymentProvider getProvider() {
        return provider;
    }

    public String getProviderPaymentId() {
        return providerPaymentId;
    }

    public Optional<String> getMethod() {
        return Optional.ofNullable(method);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "Payment[id=" + id + ", subscriptionId=" + subscriptionId + ", status=" + status + ", provider="
                + provider + ", providerPaymentId=" + providerPaymentId + "]";
    }

    private static String requireProviderPaymentId(String providerPaymentId) {
        if (providerPaymentId == null || providerPaymentId.isBlank()) {
            throw new IllegalArgumentException("Provider payment id is required");
        }
        if (providerPaymentId.length() > MAX_PROVIDER_PAYMENT_ID_LENGTH) {
            throw new IllegalArgumentException(
                    "Provider payment id must have at most " + MAX_PROVIDER_PAYMENT_ID_LENGTH + " characters");
        }
        return providerPaymentId;
    }
}
