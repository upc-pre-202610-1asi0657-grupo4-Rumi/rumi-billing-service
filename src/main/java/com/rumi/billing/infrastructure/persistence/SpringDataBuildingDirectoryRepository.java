package com.rumi.billing.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SpringDataBuildingDirectoryRepository extends JpaRepository<BuildingDirectoryJpaEntity, UUID> {

    List<BuildingDirectoryJpaEntity> findByBuildingIdIn(Collection<UUID> buildingIds);
}
