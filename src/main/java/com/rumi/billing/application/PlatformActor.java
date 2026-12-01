package com.rumi.billing.application;

import java.util.Objects;
import java.util.UUID;

/** Staff member authenticated by the API gateway. */
public record PlatformActor(UUID userId, PlatformRole role) {

    public PlatformActor {
        Objects.requireNonNull(userId, "Platform actor id is required");
        Objects.requireNonNull(role, "Platform actor role is required");
    }

    public boolean canCorrectSubscriptions() {
        return role == PlatformRole.PLATFORM_ADMIN;
    }
}
