package com.rumi.billing.infrastructure.messaging.rabbitmq;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The outbox is published on a connection of its own, apart from the listeners (Spring AMQP recommendation).
 */
class PublisherConnectionTest {

    @Test
    void theTemplatePublishesOnItsOwnConnection() {
        RabbitTemplate template = new RabbitTemplate(mock(ConnectionFactory.class));

        new BillingMessagingConfiguration().publisherConnection().customize(template);

        assertThat(ReflectionTestUtils.getField(template, "usePublisherConnection")).isEqualTo(true);
    }
}
