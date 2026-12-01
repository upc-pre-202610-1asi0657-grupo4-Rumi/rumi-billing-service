package com.rumi.billing.infrastructure.payment;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature.Result.EXPIRED;
import static com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature.Result.INVALID;
import static com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature.Result.NOT_CONFIGURED;
import static com.rumi.billing.infrastructure.payment.MercadoPagoWebhookSignature.Result.VALID;
import static org.assertj.core.api.Assertions.assertThat;

class MercadoPagoWebhookSignatureTest {

    private static final String SECRET = "test-webhook-secret";
    private static final Instant NOW = Instant.parse("2026-12-01T07:00:00Z");
    private static final String TS = String.valueOf(NOW.getEpochSecond());
    private static final String REQUEST_ID = "bb56a2f1-6aae-46ac-982e-9dcd3581d08e";

    private final MercadoPagoWebhookSignature signature =
            new MercadoPagoWebhookSignature(SECRET, Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void theHmacOfTheManifestIsTheOneMercadoPagoDocuments() {
        // HMAC-SHA256("id:123456;request-id:<id>;ts:<ts>;") with the secret, computed outside Java.
        assertThat(signature.sign(REQUEST_ID, "123456", "1764572400"))
                .isEqualTo("6b0e19c1c446a87bc99fb1559b1f91b185ac2c2b3c4f1227e9689cdc45f1d8e4");
    }

    @Test
    void aSignatureOfThisSecretSignedNowIsValid() {
        String header = "ts=" + TS + ",v1=" + signature.sign(REQUEST_ID, "123456", TS);

        assertThat(signature.verify(header, REQUEST_ID, "123456")).isEqualTo(VALID);
        assertThat(signature.verify(" ts=" + TS + " , v1=" + signature.sign(REQUEST_ID, "123456", TS).toUpperCase(),
                REQUEST_ID, "123456")).as("spaces and upper case hex").isEqualTo(VALID);
    }

    @Test
    void anAlphanumericDataIdIsSignedInLowerCase() {
        String header = "ts=" + TS + ",v1=" + signature.sign(REQUEST_ID, "abc123", TS);

        assertThat(signature.verify(header, REQUEST_ID, "ABC123")).isEqualTo(VALID);
    }

    @Test
    void aTimestampInMillisecondsIsAccepted() {
        String ts = String.valueOf(NOW.toEpochMilli());
        String header = "ts=" + ts + ",v1=" + signature.sign(REQUEST_ID, "123456", ts);

        assertThat(signature.verify(header, REQUEST_ID, "123456")).isEqualTo(VALID);
    }

    @Test
    void anotherSecretPaymentOrRequestIsInvalid() {
        String header = "ts=" + TS + ",v1=" + signature.sign(REQUEST_ID, "123456", TS);
        MercadoPagoWebhookSignature other =
                new MercadoPagoWebhookSignature("other-secret", Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(other.verify(header, REQUEST_ID, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify(header, REQUEST_ID, "999999")).as("another payment").isEqualTo(INVALID);
        assertThat(signature.verify(header, "another-request", "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=" + (NOW.getEpochSecond() + 1) + ",v1=" + signature.sign(REQUEST_ID, "123456", TS),
                REQUEST_ID, "123456")).as("ts changed").isEqualTo(INVALID);
    }

    @Test
    void aMissingOrMalformedHeaderIsInvalid() {
        String v1 = signature.sign(REQUEST_ID, "123456", TS);

        assertThat(signature.verify(null, REQUEST_ID, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=" + TS + ",v1=" + v1, null, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=" + TS + ",v1=" + v1, REQUEST_ID, null)).isEqualTo(INVALID);
        assertThat(signature.verify("v1=" + v1, REQUEST_ID, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=" + TS, REQUEST_ID, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=abc,v1=" + v1, REQUEST_ID, "123456")).isEqualTo(INVALID);
        assertThat(signature.verify("ts=" + TS + ",v1=not-hex", REQUEST_ID, "123456")).isEqualTo(INVALID);
    }

    @Test
    void aSignatureOlderOrNewerThanTheToleranceIsExpired() {
        String old = String.valueOf(NOW.minus(Duration.ofMinutes(6)).getEpochSecond());
        String future = String.valueOf(NOW.plus(Duration.ofMinutes(6)).getEpochSecond());
        String almost = String.valueOf(NOW.minus(Duration.ofMinutes(5)).getEpochSecond());

        assertThat(signature.verify("ts=" + old + ",v1=" + signature.sign(REQUEST_ID, "123456", old),
                REQUEST_ID, "123456")).isEqualTo(EXPIRED);
        assertThat(signature.verify("ts=" + future + ",v1=" + signature.sign(REQUEST_ID, "123456", future),
                REQUEST_ID, "123456")).isEqualTo(EXPIRED);
        assertThat(signature.verify("ts=" + almost + ",v1=" + signature.sign(REQUEST_ID, "123456", almost),
                REQUEST_ID, "123456")).isEqualTo(VALID);
    }

    @Test
    void withoutASecretEveryNotificationIsRefused() {
        MercadoPagoWebhookSignature none =
                new MercadoPagoWebhookSignature("", Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(none.verify("ts=" + TS + ",v1=" + signature.sign(REQUEST_ID, "123456", TS), REQUEST_ID, "123456"))
                .isEqualTo(NOT_CONFIGURED);
    }
}
