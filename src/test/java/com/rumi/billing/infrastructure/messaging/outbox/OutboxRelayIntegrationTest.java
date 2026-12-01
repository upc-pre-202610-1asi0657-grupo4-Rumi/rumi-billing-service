package com.rumi.billing.infrastructure.messaging.outbox;

import com.rumi.billing.MutableClock;
import com.rumi.billing.PostgresTestContainer;
import com.rumi.billing.domain.event.SubscriptionChanged;
import com.rumi.billing.domain.event.BillingEventOutbox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The outbox on a real PostgreSQL (docs/schema.sql), because FOR UPDATE SKIP LOCKED and jsonb are PostgreSQL
 * behavior. The publisher is a stand-in whose broker can be switched off; RabbitOutboxPublisherTest covers the real
 * RabbitMQ publisher.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "rumi.outbox.relay.batch-size=5",
        "rumi.outbox.relay.max-attempts=3",
        "rumi.outbox.relay.initial-backoff=PT10S",
        "rumi.outbox.relay.max-backoff=PT15S",
        "rumi.outbox.cleanup.retention=P7D"
})
@ActiveProfiles("test")
@Import({PostgresTestContainer.class, OutboxRelayIntegrationTest.StandIns.class})
class OutboxRelayIntegrationTest {

    private static final Instant START = Instant.parse("2026-11-28T06:00:00Z");
    private static final UUID BUILDING_ID = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");

    @TestConfiguration
    static class StandIns {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(START);
        }

        @Bean
        @Primary
        SwitchableBroker switchableBroker() {
            return new SwitchableBroker();
        }
    }

    @Autowired
    private BillingEventOutbox outbox;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxCleanup cleanup;

    @Autowired
    private SpringDataOutboxEventRepository outboxEvents;

    @Autowired
    private SwitchableBroker broker;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void resetState() {
        outboxEvents.deleteAll();
        broker.reset();
        clock.setInstant(START);
    }

    @Test
    void storesTheEventAsJsonOnlyInsideATransaction() {
        UUID subscriptionId = UUID.randomUUID();
        SubscriptionChanged event = new SubscriptionChanged(UUID.randomUUID(), subscriptionId, BUILDING_ID,
                UUID.randomUUID(), "MONTHLY", "ACTIVE", START, START.plus(Duration.ofDays(28)), START);

        assertThatThrownBy(() -> outbox.add(event)).isInstanceOf(IllegalTransactionStateException.class);
        assertThat(outboxEvents.count()).isZero();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> outbox.add(event));

        OutboxEventJpaEntity stored = onlyEvent();
        assertThat(stored.getAggregateId()).isEqualTo(subscriptionId);
        assertThat(stored.getEventType()).isEqualTo("SubscriptionChanged");
        assertThat(stored.getPayload()).contains("\"planCode\": \"MONTHLY\"").contains("\"status\": \"ACTIVE\"")
                .contains(BUILDING_ID.toString());
    }

    @Test
    void anEventStaysInTheOutboxWhileTheBrokerIsDownAndIsPublishedWhenItComesBack() {
        broker.down();
        store(UUID.randomUUID());

        assertThat(relay.relayBatch()).isZero();
        OutboxEventJpaEntity pending = onlyEvent();
        assertThat(pending.getAttempts()).isEqualTo(1);
        assertThat(pending.getLastError()).contains("Connection refused");
        assertThat(pending.getNextAttemptAt()).isEqualTo(START.plusSeconds(10));

        // Not due yet: the backoff is respected even if the broker is back.
        broker.up();
        assertThat(relay.relayBatch()).isZero();

        clock.advance(Duration.ofSeconds(10));
        assertThat(relay.relayBatch()).isEqualTo(1);
        OutboxEventJpaEntity published = onlyEvent();
        assertThat(published.getPublishedAt()).isEqualTo(START.plusSeconds(10));
        assertThat(published.getLastError()).isNull();
        assertThat(broker.published()).containsExactly(published.getEventId());

        assertThat(relay.relayBatch()).isZero();
        assertThat(broker.published()).hasSize(1);
    }

    @Test
    void anEventThatKeepsFailingIsMarkedAsFailedAfterTheMaximumAttempts() {
        broker.down();
        store(UUID.randomUUID());

        relay.relayBatch();
        clock.advance(Duration.ofSeconds(10));
        relay.relayBatch();
        // The backoff doubles (20 s) but never exceeds max-backoff (15 s).
        assertThat(onlyEvent().getNextAttemptAt()).isEqualTo(START.plusSeconds(10 + 15));
        clock.advance(Duration.ofSeconds(15));
        relay.relayBatch();

        OutboxEventJpaEntity failed = onlyEvent();
        assertThat(failed.getAttempts()).isEqualTo(3);
        assertThat(failed.getFailedAt()).isEqualTo(START.plusSeconds(25));

        broker.up();
        clock.advance(Duration.ofHours(1));
        assertThat(relay.relayBatch()).isZero();
        assertThat(broker.published()).isEmpty();
    }

    @Test
    void twoRelaysRunningAtTheSameTimeNeverPublishTheSameEvent() throws Exception {
        IntStream.range(0, 10).forEach(i -> store(UUID.randomUUID()));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = executor.submit(relay::relayBatch);
            Future<Integer> second = executor.submit(relay::relayBatch);
            assertThat(first.get(30, TimeUnit.SECONDS) + second.get(30, TimeUnit.SECONDS)).isEqualTo(10);
        } finally {
            executor.shutdownNow();
        }

        assertThat(broker.published()).hasSize(10).doesNotHaveDuplicates();
    }

    @Test
    void theCleanupDeletesPublishedAndFailedEventsOlderThanTheRetention() {
        store(UUID.randomUUID());
        relay.relayBatch();
        broker.down();
        store(UUID.randomUUID());
        for (int attempt = 0; attempt < 3; attempt++) {
            relay.relayBatch();
            clock.advance(Duration.ofSeconds(15));
        }
        broker.up();
        clock.advance(Duration.ofDays(8));
        UUID recentAggregate = UUID.randomUUID();
        store(recentAggregate);
        relay.relayBatch();

        assertThat(cleanup.deleteExpiredEvents()).isEqualTo(2);

        assertThat(outboxEvents.findAll()).singleElement()
                .satisfies(event -> assertThat(event.getAggregateId()).isEqualTo(recentAggregate));
    }

    private void store(UUID aggregateId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> outbox.add(
                new SubscriptionChanged(UUID.randomUUID(), aggregateId, BUILDING_ID, UUID.randomUUID(), "MONTHLY",
                        "PENDING_PAYMENT", null, null, clock.instant())));
    }

    private OutboxEventJpaEntity onlyEvent() {
        List<OutboxEventJpaEntity> events = outboxEvents.findAll();
        assertThat(events).hasSize(1);
        return events.getFirst();
    }

    /**
     * Stand-in for RabbitMQ: records what it receives and can be switched off.
     */
    static class SwitchableBroker implements OutboxPublisher {

        private final List<UUID> published = new CopyOnWriteArrayList<>();
        private final AtomicBoolean available = new AtomicBoolean(true);

        @Override
        public void publish(OutboxMessage message) {
            if (!available.get()) {
                throw new AmqpConnectException(new ConnectException("Connection refused"));
            }
            published.add(message.eventId());
        }

        void down() {
            available.set(false);
        }

        void up() {
            available.set(true);
        }

        void reset() {
            published.clear();
            available.set(true);
        }

        List<UUID> published() {
            return published;
        }
    }
}
