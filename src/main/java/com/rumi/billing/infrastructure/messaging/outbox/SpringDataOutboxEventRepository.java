package com.rumi.billing.infrastructure.messaging.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpringDataOutboxEventRepository extends JpaRepository<OutboxEventJpaEntity, UUID> {

    /**
     * Locks the next pending events that are due. SKIP LOCKED makes concurrent relays (several instances of the
     * service) take different events instead of waiting for each other or publishing the same event twice.
     * The rows stay locked until the transaction of the caller ends.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL AND failed_at IS NULL AND next_attempt_at <= :now
            ORDER BY occurred_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED""", nativeQuery = true)
    List<OutboxEventJpaEntity> lockNextDue(@Param("now") Instant now, @Param("limit") int limit);

    Optional<OutboxEventJpaEntity> findByEventId(UUID eventId);

    @Modifying
    @Query("DELETE FROM OutboxEventJpaEntity e WHERE e.publishedAt IS NOT NULL AND e.publishedAt < :before")
    int deletePublishedBefore(@Param("before") Instant before);

    @Modifying
    @Query("DELETE FROM OutboxEventJpaEntity e WHERE e.failedAt IS NOT NULL AND e.failedAt < :before")
    int deleteFailedBefore(@Param("before") Instant before);
}
