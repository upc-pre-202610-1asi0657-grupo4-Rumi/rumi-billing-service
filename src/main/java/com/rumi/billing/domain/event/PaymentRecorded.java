package com.rumi.billing.domain.event;

import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.Subscription;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A payment confirmed by the provider was stored, approved or rejected (T10b). IAM writes it in the audit timeline of
 * the owner. No card data: Billing never has it.
 *
 * @param method payment method reported by the provider (for example "visa" or "yape"); null if unknown
 */
public record PaymentRecorded(
        UUID eventId,
        UUID paymentId,
        UUID subscriptionId,
        UUID buildingId,
        UUID ownerId,
        BigDecimal amount,
        String currency,
        String status,
        String provider,
        String method,
        Instant occurredAt
) {

    public static final String EVENT_TYPE = "PaymentRecorded";

    public static PaymentRecorded of(Subscription subscription, Payment payment) {
        return new PaymentRecorded(UUID.randomUUID(), payment.getId(), subscription.getId(),
                subscription.getBuildingId(), subscription.getOwnerId(), payment.getAmount().amount(),
                payment.getAmount().currency(), payment.getStatus().name(), payment.getProvider().name(),
                payment.getMethod().orElse(null), payment.getCreatedAt());
    }
}
