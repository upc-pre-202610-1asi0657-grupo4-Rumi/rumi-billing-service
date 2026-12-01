package com.rumi.billing.infrastructure.messaging.rabbitmq;

import com.rumi.billing.PostgresTestContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.RabbitMQContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The listener on a real RabbitMQ and PostgreSQL. Messages are published exactly as rumi-building-service does: raw
 * JSON on rumi.building-management.events with routing key building-management.building.registered.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.rabbitmq.listener.simple.auto-startup=true",
        "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
})
@ActiveProfiles("test")
@Import(PostgresTestContainer.class)
class BuildingRegisteredSubscriberIntegrationTest {

    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    private static final UUID BUILDING_ID = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final UUID ADMINISTRATOR_ID = UUID.fromString("c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f");
    private static final Instant OCCURRED_AT = Instant.parse("2026-11-28T06:00:00Z");

    static {
        RABBIT.start();
    }

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void startClean() {
        jdbcTemplate.update("DELETE FROM processed_events");
        jdbcTemplate.update("DELETE FROM building_directory");
        while (rabbitTemplate.receive(BillingMessagingConfiguration.BUILDING_REGISTERED_DLQ) != null) {
            // drain the dead letters of earlier tests
        }
    }

    @Test
    void addsTheBuildingWithItsNameAndAdministrator() {
        UUID eventId = UUID.randomUUID();

        publish(event(eventId, "Torre Rumi", OCCURRED_AT));

        awaitUntil(() -> processed(eventId) == 1);
        assertThat(directory()).containsExactly("Torre Rumi " + ADMINISTRATOR_ID);
    }

    @Test
    void theSameEventDeliveredTwiceIsAppliedOnce() {
        UUID eventId = UUID.randomUUID();
        String event = event(eventId, "Torre Rumi", OCCURRED_AT);

        publish(event);
        publish(event);

        awaitUntil(() -> processed(eventId) == 1);
        sleep(Duration.ofSeconds(1));
        assertThat(processed(eventId)).isEqualTo(1);
        assertThat(directory()).containsExactly("Torre Rumi " + ADMINISTRATOR_ID);
        assertThat(rabbitTemplate.receive(BillingMessagingConfiguration.BUILDING_REGISTERED_DLQ)).isNull();
    }

    @Test
    void anOlderEventDoesNotOverwriteANewerOne() {
        UUID newer = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        publish(event(newer, "Nombre nuevo", OCCURRED_AT));
        awaitUntil(() -> processed(newer) == 1);

        publish(event(older, "Nombre viejo", OCCURRED_AT.minusSeconds(60)));

        awaitUntil(() -> processed(older) == 1);
        assertThat(directory()).containsExactly("Nombre nuevo " + ADMINISTRATOR_ID);
    }

    @Test
    void anEventWithoutTheNameGoesToTheDeadLetterQueue() {
        String withoutName = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"buildingId\":\"" + BUILDING_ID
                + "\",\"administratorId\":\"" + ADMINISTRATOR_ID + "\",\"occurredAt\":\"" + OCCURRED_AT + "\"}";

        publish(withoutName);

        Message deadLetter = rabbitTemplate.receive(BillingMessagingConfiguration.BUILDING_REGISTERED_DLQ, 10_000);
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody(), StandardCharsets.UTF_8)).isEqualTo(withoutName);
        assertThat(directory()).isEmpty();
    }

    @Test
    void aMalformedMessageGoesToTheDeadLetterQueue() {
        publish("{\"eventId\":\"not-a-uuid\"}");

        assertThat(rabbitTemplate.receive(BillingMessagingConfiguration.BUILDING_REGISTERED_DLQ, 10_000)).isNotNull();
    }

    private void publish(String json) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        rabbitTemplate.send(BillingMessagingConfiguration.BUILDING_MANAGEMENT_EXCHANGE,
                BillingMessagingConfiguration.BUILDING_REGISTERED_ROUTING_KEY,
                new Message(json.getBytes(StandardCharsets.UTF_8), properties));
    }

    private static String event(UUID eventId, String name, Instant occurredAt) {
        return "{\"eventId\":\"" + eventId + "\",\"buildingId\":\"" + BUILDING_ID + "\",\"administratorId\":\""
                + ADMINISTRATOR_ID + "\",\"name\":\"" + name + "\",\"occurredAt\":\"" + occurredAt + "\"}";
    }

    private List<String> directory() {
        return jdbcTemplate.queryForList("SELECT name || ' ' || administrator_id FROM building_directory",
                String.class);
    }

    private int processed(UUID eventId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId);
        return count == null ? 0 : count;
    }

    private static void awaitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within 10 seconds");
            }
            sleep(Duration.ofMillis(100));
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
