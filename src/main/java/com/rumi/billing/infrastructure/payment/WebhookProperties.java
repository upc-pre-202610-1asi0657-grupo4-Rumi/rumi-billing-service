package com.rumi.billing.infrastructure.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Objects;

/**
 * rumi.payments.webhook.*: the signed webhook of Mercado Pago. The secret is the one of the Webhooks section of the
 * application in Mercado Pago (MERCADOPAGO_WEBHOOK_SECRET); it only comes from the environment and is never logged.
 * Without it every notification is refused, so payments are confirmed only when the buyer comes back to Rumi.
 *
 * @param secret    secret key that signs the x-signature header
 * @param tolerance how old the ts of a signature can be (replays older than this are refused)
 */
@ConfigurationProperties(prefix = "rumi.payments.webhook")
public record WebhookProperties(String secret, Duration tolerance) {

    public WebhookProperties {
        secret = secret == null ? "" : secret.trim();
        tolerance = Objects.requireNonNullElse(tolerance, Duration.ofMinutes(5));
    }

    public boolean configured() {
        return !secret.isEmpty();
    }

    /** Never prints the secret. */
    @Override
    public String toString() {
        return "WebhookProperties[secret=" + (configured() ? "<set>" : "<none>") + ", tolerance=" + tolerance + "]";
    }
}
