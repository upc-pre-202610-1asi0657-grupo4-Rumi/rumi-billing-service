package com.rumi.billing.domain.repository;

import com.rumi.billing.domain.model.BuildingDirectoryEntry;

import java.util.Optional;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BuildingDirectoryRepository {

    Optional<BuildingDirectoryEntry> findById(UUID buildingId);

    List<BuildingDirectoryEntry> findAllByIds(Collection<UUID> buildingIds);

    void save(BuildingDirectoryEntry entry);
}
