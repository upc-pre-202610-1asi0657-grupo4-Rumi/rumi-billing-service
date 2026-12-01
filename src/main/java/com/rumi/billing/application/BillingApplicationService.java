package com.rumi.billing.application;

import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.domain.model.Payment;
import com.rumi.billing.domain.model.Plan;
import com.rumi.billing.domain.model.Subscription;
import com.rumi.billing.domain.repository.PlanRepository;
import com.rumi.billing.domain.repository.SubscriptionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Use cases of Billing for the administrator of a building: list the plans and choose one (US05), read the
 * subscription and its payments (US07). Paying it (US24) is CheckoutApplicationService. The owner of every
 * subscription is the administrator who chose it; anyone else gets "not found".
 */
@Service
public class BillingApplicationService {

    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final BillingEventOutbox events;
    private final Clock clock;

    public BillingApplicationService(PlanRepository planRepository, SubscriptionRepository subscriptionRepository,
                                     BillingEventOutbox events, Clock clock) {
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Plan> listPlans() {
        return planRepository.findAll();
    }

    /**
     * Creates the subscription of the building as {@code PENDING_PAYMENT}, if the building is in the token of the
     * administrator (X-Building-Id); otherwise {@link BuildingAccessDeniedException}. A building with a subscription pending
     * payment or still active cannot choose again; an active one whose expiry has passed is stored as
     * {@code EXPIRED} first, and the building may then choose.
     */
    @Transactional
    public Subscription chooseSubscription(AdministratorContext administrator, UUID buildingId, String planCode) {
        if (!administrator.administers(buildingId)) {
            throw new BuildingAccessDeniedException();
        }
        UUID ownerId = administrator.userId();
        Plan plan = planRepository.findByCode(planCode).orElseThrow(PlanNotFoundException::new);
        Instant now = Timestamps.now(clock);
        Optional<Subscription> open = subscriptionRepository.findOpenByBuildingIdForUpdate(buildingId);
        if (open.isPresent()) {
            Subscription current = open.get();
            if (!current.expireIfDue(now)) {
                throw new BuildingAlreadySubscribedException();
            }
            subscriptionRepository.save(current);
            events.add(SubscriptionChanged.of(current, now));
        }
        Subscription chosen;
        try {
            chosen = subscriptionRepository.save(Subscription.choose(UUID.randomUUID(), ownerId, buildingId, plan, now));
        } catch (DataIntegrityViolationException concurrentChoice) {
            throw new BuildingAlreadySubscribedException();
        }
        events.add(SubscriptionChanged.of(chosen, now));
        return chosen;
    }

    /**
     * Every subscription of a building, newest first, with its status as of now: any administrator of the building
     * (in the token) reads them, not only the one who chose the plan. A building not in the token is refused before
     * reading anything (403).
     */
    @Transactional(readOnly = true)
    public List<SubscriptionDetails> listSubscriptions(AdministratorContext administrator, UUID buildingId) {
        if (!administrator.administers(buildingId)) {
            throw new BuildingAccessDeniedException();
        }
        Instant now = Timestamps.now(clock);
        return subscriptionRepository.findByBuildingId(buildingId).stream()
                .map(subscription -> new SubscriptionDetails(subscription, subscription.statusAt(now)))
                .toList();
    }

    @Transactional(readOnly = true)
    public SubscriptionDetails getSubscription(UUID ownerId, UUID subscriptionId) {
        Subscription subscription = ownedSubscription(ownerId, subscriptionId);
        return new SubscriptionDetails(subscription, subscription.statusAt(Timestamps.now(clock)));
    }

    /**
     * Every payment attempt of the subscription, approved or rejected, newest first.
     */
    @Transactional(readOnly = true)
    public List<Payment> listPayments(UUID ownerId, UUID subscriptionId) {
        List<Payment> payments = new ArrayList<>(ownedSubscription(ownerId, subscriptionId).getPayments());
        Collections.reverse(payments);
        payments.sort(Comparator.comparing(Payment::getCreatedAt).reversed());
        return payments;
    }

    private Subscription ownedSubscription(UUID ownerId, UUID subscriptionId) {
        return subscriptionRepository.findById(subscriptionId)
                .filter(subscription -> subscription.belongsTo(ownerId))
                .orElseThrow(SubscriptionNotFoundException::new);
    }
}
