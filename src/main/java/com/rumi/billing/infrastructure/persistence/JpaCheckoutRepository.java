package com.rumi.billing.infrastructure.persistence;

import com.rumi.billing.domain.model.Checkout;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.repository.CheckoutRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaCheckoutRepository implements CheckoutRepository {

    private final SpringDataCheckoutRepository springDataRepository;

    public JpaCheckoutRepository(SpringDataCheckoutRepository springDataRepository) {
        this.springDataRepository = springDataRepository;
    }

    @Override
    public Optional<Checkout> findById(UUID id) {
        return springDataRepository.findById(id).map(JpaCheckoutRepository::toDomain);
    }

    @Override
    public Optional<Checkout> findLatestBySubscriptionId(UUID subscriptionId) {
        return springDataRepository.findFirstBySubscriptionIdOrderByCreatedAtDescIdDesc(subscriptionId)
                .map(JpaCheckoutRepository::toDomain);
    }

    @Override
    public Checkout save(Checkout checkout) {
        springDataRepository.saveAndFlush(new CheckoutJpaEntity(checkout.getId(), checkout.getSubscriptionId(),
                checkout.getProvider(), checkout.getPreferenceId(), checkout.getCheckoutUrl(),
                checkout.getAmount().amount(), checkout.getAmount().currency(), checkout.getStatus(),
                checkout.getCreatedAt(), checkout.getExpiresAt()));
        return checkout;
    }

    private static Checkout toDomain(CheckoutJpaEntity entity) {
        return new Checkout(entity.getId(), entity.getSubscriptionId(), entity.getProvider(), entity.getPreferenceId(),
                entity.getCheckoutUrl(), new Money(entity.getAmount(), entity.getCurrency()), entity.getStatus(),
                entity.getCreatedAt(), entity.getExpiresAt());
    }
}
