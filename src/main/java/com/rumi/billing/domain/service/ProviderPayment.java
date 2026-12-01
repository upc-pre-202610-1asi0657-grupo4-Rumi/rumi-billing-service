package com.rumi.billing.domain.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A payment as the provider reports it. Billing checks {@code externalReference}, {@code amount} and {@code currency}
 * against its own checkout before trusting it. {@code method} is the payment method of the provider (for example
 * {@code visa} or {@code yape}); there is no card data.
 */
public record ProviderPayment(String id, Status status, BigDecimal amount, String currency, String externalReference,
                              String method, Instant approvedAt) {

    /** The statuses Billing acts on; any other status of the provider (refunded, charged back...) is OTHER. */
    public enum Status { APPROVED, PENDING, REJECTED, OTHER }

    public ProviderPayment {
        Objects.requireNonNull(id, "Payment id is required");
        Objects.requireNonNull(status, "Payment status is required");
    }
}
