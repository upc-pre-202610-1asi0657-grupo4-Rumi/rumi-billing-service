package com.rumi.billing.infrastructure.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

@Schema(name = "PlatformSubscriptionCorrectionRequest",
        description = "Audited correction: extend an active expiry, or cancel with explicit target confirmation")
public record PlatformSubscriptionCorrectionRequest(
        @Schema(description = "Reason, 10 to 500 characters, without personal data",
                example = "Approved support ticket 1240")
        @NotBlank @Size(min = 10, max = 500)
        String reason,
        @Schema(description = "New expiry; it must extend the current active period", nullable = true,
                example = "2027-01-20T12:00:00Z")
        Instant expiresAt,
        @Schema(description = "Set true to cancel; requires confirm and confirmTarget", nullable = true)
        Boolean cancel,
        @Schema(description = "Must be true for cancellation", nullable = true)
        Boolean confirm,
        @Schema(description = "Must equal the subscription id in the path for cancellation", nullable = true)
        UUID confirmTarget
) {

    @AssertTrue(message = "provide either expiresAt, or cancel=true with confirm=true and confirmTarget")
    public boolean isCorrectionRequestValid() {
        if (expiresAt != null) {
            return cancel == null && confirm == null && confirmTarget == null;
        }
        return Boolean.TRUE.equals(cancel) && Boolean.TRUE.equals(confirm) && confirmTarget != null;
    }
}
