package com.rumi.billing.infrastructure.persistence;

import java.util.List;
import com.rumi.billing.domain.model.Money;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.PaymentProvider;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.model.SubscriptionStatus;
import com.rumi.billing.domain.model.SubscriptionSearchResult;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.time.Instant;

@Repository
public class JpaSubscriptionRepository implements SubscriptionRepository {

    private static final Set<SubscriptionStatus> OPEN = EnumSet.of(SubscriptionStatus.PENDING_PAYMENT,
            SubscriptionStatus.ACTIVE);

    private final SpringDataSubscriptionRepository subscriptions;
    private final SpringDataPaymentRepository payments;
    private final SpringDataPlanRepository plans;

    public JpaSubscriptionRepository(SpringDataSubscriptionRepository subscriptions,
                                     SpringDataPaymentRepository payments, SpringDataPlanRepository plans) {
        this.subscriptions = subscriptions;
        this.payments = payments;
        this.plans = plans;
    }

    @Override
    public Optional<Subscription> findById(UUID id) {
        return subscriptions.findById(id).map(this::toDomain);
    }

    @Override
    public List<Subscription> findByBuildingId(UUID buildingId) {
        return subscriptions.findByBuildingIdOrderByCreatedAtDescIdDesc(buildingId).stream().map(this::toDomain)
                .toList();
    }

    @Override
    public SubscriptionSearchResult findForPlatform(SubscriptionStatus status, UUID buildingId, Instant now,
                                                    int page, int size) {
        Pageable pageable = PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<SubscriptionJpaEntity> result = subscriptions.findForPlatform(status, buildingId, now,
                SubscriptionStatus.ACTIVE, SubscriptionStatus.EXPIRED, pageable);
        return new SubscriptionSearchResult(result.getContent().stream().map(this::toDomainSummary).toList(),
                result.getTotalElements());
    }

    @Override
    public Optional<Subscription> findByIdForUpdate(UUID id) {
        return subscriptions.findByIdForUpdate(id).map(this::toDomain);
    }

    @Override
    public Optional<Subscription> findOpenByBuildingIdForUpdate(UUID buildingId) {
        return subscriptions.findByBuildingIdAndStatusInForUpdate(buildingId, OPEN).map(this::toDomain);
    }

    @Override
    public Optional<Payment> findPayment(PaymentProvider provider, String providerPaymentId) {
        return payments.findByProviderAndProviderPaymentId(provider, providerPaymentId)
                .map(JpaSubscriptionRepository::toDomain);
    }

    /**
     * Payments never change once made, so only the ones not stored yet are inserted.
     */
    @Override
    public Subscription save(Subscription subscription) {
        subscriptions.saveAndFlush(toEntity(subscription));
        Set<UUID> stored = payments.findIdsBySubscriptionId(subscription.getId());
        subscription.getPayments().stream()
                .filter(payment -> !stored.contains(payment.getId()))
                .forEach(payment -> payments.saveAndFlush(toEntity(payment)));
        return subscription;
    }

    private SubscriptionJpaEntity toEntity(Subscription subscription) {
        return new SubscriptionJpaEntity(
                subscription.getId(),
                subscription.getOwnerId(),
                subscription.getBuildingId(),
                plans.getReferenceById(subscription.getPlan().getId()),
                subscription.getStatus(),
                subscription.getStartsAt().orElse(null),
                subscription.getExpiresAt().orElse(null),
                subscription.getCreatedAt()
        );
    }

    private Subscription toDomain(SubscriptionJpaEntity entity) {
        return new Subscription(
                entity.getId(),
                entity.getOwnerId(),
                entity.getBuildingId(),
                JpaPlanRepository.toDomain(entity.getPlan()),
                entity.getStatus(),
                entity.getStartsAt(),
                entity.getExpiresAt(),
                entity.getCreatedAt(),
                payments.findBySubscriptionIdOrderByCreatedAtAscIdAsc(entity.getId()).stream()
                        .map(JpaSubscriptionRepository::toDomain)
                        .toList()
        );
    }

    private Subscription toDomainSummary(SubscriptionJpaEntity entity) {
        return new Subscription(entity.getId(), entity.getOwnerId(), entity.getBuildingId(),
                JpaPlanRepository.toDomain(entity.getPlan()), entity.getStatus(), entity.getStartsAt(),
                entity.getExpiresAt(), entity.getCreatedAt(), List.of());
    }

    private static PaymentJpaEntity toEntity(Payment payment) {
        return new PaymentJpaEntity(
                payment.getId(),
                payment.getSubscriptionId(),
                payment.getAmount().amount(),
                payment.getAmount().currency(),
                payment.getStatus(),
                payment.getProvider(),
                payment.getProviderPaymentId(),
                payment.getMethod().orElse(null),
                payment.getCreatedAt()
        );
    }

    private static Payment toDomain(PaymentJpaEntity entity) {
        return new Payment(
                entity.getId(),
                entity.getSubscriptionId(),
                new Money(entity.getAmount(), entity.getCurrency()),
                entity.getStatus(),
                entity.getProvider(),
                entity.getProviderPaymentId(),
                entity.getPaymentMethod(),
                entity.getCreatedAt()
        );
    }
}
