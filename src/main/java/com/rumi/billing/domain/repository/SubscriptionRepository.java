package com.rumi.billing.domain.repository;

import java.util.List;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.model.SubscriptionSearchResult;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Loads and saves the {@link Subscription} aggregate together with its payments, oldest payment first.
 */
public interface SubscriptionRepository {

    Optional<Subscription> findById(UUID id);

    /** Every subscription of the building, the open one and its history, newest first. */
    List<Subscription> findByBuildingId(UUID buildingId);

    /** Paged platform search; ACTIVE and EXPIRED filters use status as of {@code now}. */
    SubscriptionSearchResult findForPlatform(SubscriptionStatus status, UUID buildingId, Instant now, int page, int size);

    /**
     * Loads the subscription and locks its row until the transaction ends, so that two payments of the same
     * subscription run one after the other.
     */
    Optional<Subscription> findByIdForUpdate(UUID id);

    /**
     * The subscription of the building whose stored status is open ({@code PENDING_PAYMENT} or {@code ACTIVE}),
     * locked until the transaction ends.
     */
    Optional<Subscription> findOpenByBuildingIdForUpdate(UUID buildingId);

    /**
     * The payment already stored for a payment of the provider, if any: a payment of the provider is stored once.
     */
    Optional<Payment> findPayment(PaymentProvider provider, String providerPaymentId);

    /**
     * Saves the subscription and inserts its new payments. It writes at once, so that a second open subscription for
     * the same building or a payment of the provider stored twice fails here, on the unique indexes.
     */
    Subscription save(Subscription subscription);
}
