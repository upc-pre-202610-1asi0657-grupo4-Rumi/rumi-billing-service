package com.rumi.billing.application;

import com.rumi.billing.domain.model.Checkout;
import com.rumi.billing.domain.repository.CheckoutRepository;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

class InMemoryCheckoutRepository implements CheckoutRepository {

    final Map<UUID, Checkout> checkouts = new LinkedHashMap<>();

    @Override
    public Optional<Checkout> findById(UUID id) {
        return Optional.ofNullable(checkouts.get(id)).map(InMemoryCheckoutRepository::copy);
    }

    @Override
    public Optional<Checkout> findLatestBySubscriptionId(UUID subscriptionId) {
        return checkouts.values().stream()
                .filter(checkout -> checkout.belongsTo(subscriptionId))
                .max(Comparator.comparing(Checkout::getCreatedAt))
                .map(InMemoryCheckoutRepository::copy);
    }

    @Override
    public Checkout save(Checkout checkout) {
        checkouts.put(checkout.getId(), copy(checkout));
        return checkout;
    }

    private static Checkout copy(Checkout checkout) {
        return new Checkout(checkout.getId(), checkout.getSubscriptionId(), checkout.getProvider(),
                checkout.getPreferenceId(), checkout.getCheckoutUrl(), checkout.getAmount(), checkout.getStatus(),
                checkout.getCreatedAt(), checkout.getExpiresAt());
    }
}
