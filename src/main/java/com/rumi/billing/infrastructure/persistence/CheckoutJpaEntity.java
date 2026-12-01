package com.rumi.billing.infrastructure.persistence;

import com.rumi.billing.domain.model.Checkout;
import com.rumi.billing.domain.model.PaymentProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Row of a checkout page created at the payment provider.
 */
@Entity
@Table(name = "checkouts")
public class CheckoutJpaEntity {

    @Id
    private UUID id;

    @Column(name = "subscription_id", nullable = false)
    private UUID subscriptionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private PaymentProvider provider;

    @Column(name = "preference_id", nullable = false, length = 100)
    private String preferenceId;

    @Column(name = "checkout_url", nullable = false, length = 500)
    private String checkoutUrl;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Checkout.Status status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected CheckoutJpaEntity() {
    }

    @SuppressWarnings("java:S107")
    public CheckoutJpaEntity(UUID id, UUID subscriptionId, PaymentProvider provider, String preferenceId,
                             String checkoutUrl, BigDecimal amount, String currency, Checkout.Status status,
                             Instant createdAt, Instant expiresAt) {
        this.id = id;
        this.subscriptionId = subscriptionId;
        this.provider = provider;
        this.preferenceId = preferenceId;
        this.checkoutUrl = checkoutUrl;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public Checkout.Status getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
