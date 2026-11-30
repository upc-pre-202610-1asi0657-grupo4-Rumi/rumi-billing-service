package com.rumi.billing.infrastructure.messaging.rabbitmq;

import com.rumi.billing.domain.event.PaymentRecorded;
import com.rumi.billing.domain.event.SubscriptionChanged;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The exchange where Billing publishes its events (T10b), and the queue of Billing on the Building Management
 * exchange. Billing declares no queues on its own exchange: each consumer declares and binds its own. A message that
 * cannot be applied goes to the dead letter queue instead of being redelivered forever.
 */
@Configuration
public class BillingMessagingConfiguration {

    public static final String EVENTS_EXCHANGE = "rumi.billing.events";
    public static final String SUBSCRIPTION_CHANGED_ROUTING_KEY = "billing.subscription.changed";
    public static final String PAYMENT_RECORDED_ROUTING_KEY = "billing.payment.recorded";

    public static final String BUILDING_MANAGEMENT_EXCHANGE = "rumi.building-management.events";
    public static final String BUILDING_REGISTERED_ROUTING_KEY = "building-management.building.registered";
    public static final String BUILDING_REGISTERED_QUEUE = "rumi.billing.building-registered";
    public static final String BUILDING_REGISTERED_DLQ = BUILDING_REGISTERED_QUEUE + ".dlq";

    static String routingKeyFor(String eventType) {
        if (SubscriptionChanged.EVENT_TYPE.equals(eventType)) {
            return SUBSCRIPTION_CHANGED_ROUTING_KEY;
        }
        if (PaymentRecorded.EVENT_TYPE.equals(eventType)) {
            return PAYMENT_RECORDED_ROUTING_KEY;
        }
        throw new IllegalArgumentException("No routing key for event type " + eventType);
    }

    @Bean
    public TopicExchange billingEventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange buildingManagementEventsExchange() {
        return new TopicExchange(BUILDING_MANAGEMENT_EXCHANGE, true, false);
    }

    @Bean
    public Queue buildingRegisteredQueue() {
        return QueueBuilder.durable(BUILDING_REGISTERED_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(BUILDING_REGISTERED_DLQ)
                .build();
    }

    @Bean
    public Queue buildingRegisteredDeadLetterQueue() {
        return QueueBuilder.durable(BUILDING_REGISTERED_DLQ).build();
    }

    @Bean
    public Binding buildingRegisteredBinding(Queue buildingRegisteredQueue,
                                             TopicExchange buildingManagementEventsExchange) {
        return BindingBuilder.bind(buildingRegisteredQueue)
                .to(buildingManagementEventsExchange)
                .with(BUILDING_REGISTERED_ROUTING_KEY);
    }

    /**
     * The outbox relay publishes on its own connection: while the broker is down, the listeners retrying to connect
     * never hold it up, so a failed attempt is recorded and backed off at once (and a publisher never blocks the
     * consumers).
     */
    @Bean
    public RabbitTemplateCustomizer publisherConnection() {
        return template -> template.setUsePublisherConnection(true);
    }
}
