package com.rumi.billing.domain.repository;

import com.rumi.billing.domain.model.BuildingDirectoryEntry;

import java.util.Optional;
import java.util.UUID;

public interface BuildingDirectoryRepository {

    Optional<BuildingDirectoryEntry> findById(UUID buildingId);

    void save(BuildingDirectoryEntry entry);
}
