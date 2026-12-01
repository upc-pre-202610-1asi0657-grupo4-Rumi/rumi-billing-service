package com.rumi.billing.infrastructure.messaging.rabbitmq;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Connecting to RabbitMQ has an explicit timeout. With the default of Spring (60 s), the first connection to a broker
 * that just went away hung for about 14 s in Docker (e2e-building-access): the outbox relay recorded its first failed
 * attempt late.
 */
class RabbitConnectionTimeoutTest {

    @Test
    void connectingToTheBrokerGivesUpAfterThreeSeconds() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();

        assertThat(properties).containsEntry("spring.rabbitmq.connection-timeout", "3s");
    }
}
