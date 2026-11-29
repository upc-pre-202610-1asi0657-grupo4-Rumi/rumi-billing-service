package com.rumi.billing.domain.repository;

import com.rumi.billing.domain.model.Checkout;

import java.util.Optional;
import java.util.UUID;

/**
 * The checkout pages created for the subscriptions (table checkouts).
 */
public interface CheckoutRepository {

    Optional<Checkout> findById(UUID id);

    /** The newest checkout of the subscription, whatever its status. */
    Optional<Checkout> findLatestBySubscriptionId(UUID subscriptionId);

    Checkout save(Checkout checkout);
}
