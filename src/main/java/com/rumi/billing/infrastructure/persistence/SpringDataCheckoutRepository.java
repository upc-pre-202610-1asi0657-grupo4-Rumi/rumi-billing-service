package com.rumi.billing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataCheckoutRepository extends JpaRepository<CheckoutJpaEntity, UUID> {

    Optional<CheckoutJpaEntity> findFirstBySubscriptionIdOrderByCreatedAtDescIdDesc(UUID subscriptionId);
}
