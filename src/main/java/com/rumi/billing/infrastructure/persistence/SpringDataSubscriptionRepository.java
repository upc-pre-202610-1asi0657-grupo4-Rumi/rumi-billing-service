package com.rumi.billing.infrastructure.persistence;

import java.util.List;
import com.rumi.billing.domain.model.SubscriptionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

public interface SpringDataSubscriptionRepository extends JpaRepository<SubscriptionJpaEntity, UUID> {

    List<SubscriptionJpaEntity> findByBuildingIdOrderByCreatedAtDescIdDesc(UUID buildingId);

    @Query(value = """
            select s from SubscriptionJpaEntity s
            where (:buildingId is null or s.buildingId = :buildingId)
              and (:status is null
                or (:status = :expired and (s.status = :expired or (s.status = :active and s.expiresAt <= :now)))
                or (:status = :active and s.status = :active and s.expiresAt > :now)
                or (:status <> :active and :status <> :expired and s.status = :status))
            """,
            countQuery = """
            select count(s) from SubscriptionJpaEntity s
            where (:buildingId is null or s.buildingId = :buildingId)
              and (:status is null
                or (:status = :expired and (s.status = :expired or (s.status = :active and s.expiresAt <= :now)))
                or (:status = :active and s.status = :active and s.expiresAt > :now)
                or (:status <> :active and :status <> :expired and s.status = :status))
            """)
    Page<SubscriptionJpaEntity> findForPlatform(@Param("status") SubscriptionStatus status,
                                                @Param("buildingId") UUID buildingId,
                                                @Param("now") Instant now,
                                                @Param("active") SubscriptionStatus active,
                                                @Param("expired") SubscriptionStatus expired,
                                                Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SubscriptionJpaEntity s where s.id = :id")
    Optional<SubscriptionJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SubscriptionJpaEntity s where s.buildingId = :buildingId and s.status in :statuses")
    Optional<SubscriptionJpaEntity> findByBuildingIdAndStatusInForUpdate(
            @Param("buildingId") UUID buildingId, @Param("statuses") Collection<SubscriptionStatus> statuses);
}
