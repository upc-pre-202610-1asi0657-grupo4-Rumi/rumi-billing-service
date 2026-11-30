package com.rumi.billing.infrastructure.messaging.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.domain.event.BillingEventOutbox;
import com.rumi.billing.domain.event.PaymentRecorded;
import com.rumi.billing.domain.event.SubscriptionChanged;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Stores the events as JSON in outbox_events. MANDATORY: it refuses to run outside the transaction that changes
 * the subscription, which is what makes the outbox atomic. The aggregate is the subscription.
 */
@Component
public class JpaBillingEventOutbox implements BillingEventOutbox {

    private final SpringDataOutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public JpaBillingEventOutbox(SpringDataOutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(SubscriptionChanged event) {
        store(event.eventId(), event.subscriptionId(), SubscriptionChanged.EVENT_TYPE, event, event.occurredAt());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(PaymentRecorded event) {
        store(event.eventId(), event.subscriptionId(), PaymentRecorded.EVENT_TYPE, event, event.occurredAt());
    }

    private void store(UUID eventId, UUID aggregateId, String eventType, Object event, Instant occurredAt) {
        repository.save(new OutboxEventJpaEntity(eventId, aggregateId, eventType, toJson(event), occurredAt));
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize event " + event.getClass().getSimpleName(), exception);
        }
    }
}
