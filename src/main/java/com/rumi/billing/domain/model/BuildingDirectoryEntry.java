package com.rumi.billing.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Local copy of the name and administrator of a building of Building Management (T10b), fed by its events, so the
 * platform can list subscriptions with the name of the building without calling Building.
 *
 * @param updatedAt when the event that wrote it occurred; an older event never overwrites a newer one
 */
public record BuildingDirectoryEntry(UUID buildingId, String name, UUID administratorId, Instant updatedAt) {

    public BuildingDirectoryEntry {
        Objects.requireNonNull(buildingId, "buildingId is required");
        Objects.requireNonNull(name, "name is required");
        Objects.requireNonNull(administratorId, "administratorId is required");
        Objects.requireNonNull(updatedAt, "updatedAt is required");
    }

    public boolean isNewerThan(Instant occurredAt) {
        return updatedAt.isAfter(occurredAt);
    }
}
