package com.rumi.billing.application;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The signed-in administrator as the API gateway forwards it: its user id (X-User-Id) and the buildings it belongs to
 * (X-Building-Id, the buildingIds claim of the token).
 */
public record AdministratorContext(UUID userId, Set<UUID> buildingIds) {

    public AdministratorContext {
        Objects.requireNonNull(userId, "User id is required");
        buildingIds = Set.copyOf(Objects.requireNonNull(buildingIds, "Building ids are required"));
    }

    public boolean administers(UUID buildingId) {
        return buildingIds.contains(buildingId);
    }
}
