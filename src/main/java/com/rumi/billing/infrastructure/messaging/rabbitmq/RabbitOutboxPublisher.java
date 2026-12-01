package com.rumi.billing.infrastructure.messaging.rabbitmq;

import com.rumi.billing.infrastructure.messaging.outbox.OutboxMessage;
import com.rumi.billing.infrastructure.messaging.outbox.OutboxProperties;
import com.rumi.billing.infrastructure.messaging.outbox.OutboxPublisher;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publishes an outbox event to RabbitMQ and waits for the publisher confirm. The message is mandatory: if no queue
 * is bound for its routing key the broker returns it, and this counts as a failure, so the event stays in the
 * outbox until the consumer has declared its queue. The JSON payload is sent as is; messageId is the eventId.
 */
@Component
@ConditionalOnProperty(name = "rumi.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class RabbitOutboxPublisher implements OutboxPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    public RabbitOutboxPublisher(RabbitTemplate rabbitTemplate, OutboxProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = properties.relay().publishTimeout();
    }

    @Override
    public void publish(OutboxMessage outboxMessage) {
        String routingKey = BillingMessagingConfiguration.routingKeyFor(outboxMessage.eventType());
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setMessageId(outboxMessage.eventId().toString());
        properties.setType(outboxMessage.eventType());
        Message message = new Message(outboxMessage.payload().getBytes(StandardCharsets.UTF_8), properties);

        CorrelationData correlation = new CorrelationData(outboxMessage.eventId().toString());
        rabbitTemplate.send(BillingMessagingConfiguration.EVENTS_EXCHANGE, routingKey, message, correlation);

        CorrelationData.Confirm confirm = awaitConfirm(correlation);
        if (!confirm.isAck()) {
            throw new OutboxPublishException("The broker rejected the event: " + confirm.getReason());
        }
        if (correlation.getReturned() != null) {
            throw new OutboxPublishException("No queue is bound to routing key " + routingKey);
        }
    }

    private CorrelationData.Confirm awaitConfirm(CorrelationData correlation) {
        try {
            return correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new OutboxPublishException("Interrupted while waiting for the publisher confirm");
        } catch (ExecutionException | TimeoutException exception) {
            throw new OutboxPublishException("No publisher confirm within " + confirmTimeout);
        }
    }
}
