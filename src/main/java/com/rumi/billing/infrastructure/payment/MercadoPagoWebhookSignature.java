package com.rumi.billing.infrastructure.payment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Checks the x-signature header of a Mercado Pago webhook. Mercado Pago signs the manifest
 * {@code id:<data.id>;request-id:<x-request-id>;ts:<ts>;} with HMAC-SHA256 and the secret of the application, and sends
 * {@code x-signature: ts=<ts>,v1=<hex>}. A signature is valid when v1 matches (compared in constant time) and ts is not
 * older (or newer) than the tolerance, so a captured notification cannot be replayed later.
 */
public class MercadoPagoWebhookSignature {

    /** ts above this is in milliseconds; below, in seconds. */
    private static final long MILLISECONDS_THRESHOLD = 100_000_000_000L;

    private final byte[] secret;
    private final Duration tolerance;
    private final Clock clock;

    public MercadoPagoWebhookSignature(String secret, Duration tolerance, Clock clock) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.tolerance = tolerance;
        this.clock = clock;
    }

    /**
     * @param signature the x-signature header
     * @param requestId the x-request-id header
     * @param dataId    the data.id query parameter (the payment id)
     * @return VALID, or why the notification is refused
     */
    public Result verify(String signature, String requestId, String dataId) {
        if (secret.length == 0) {
            return Result.NOT_CONFIGURED;
        }
        if (isBlank(signature) || isBlank(requestId) || isBlank(dataId)) {
            return Result.INVALID;
        }
        String ts = null;
        String v1 = null;
        for (String part : signature.split(",")) {
            String[] pair = part.split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            String key = pair[0].trim();
            if (key.equals("ts")) {
                ts = pair[1].trim();
            } else if (key.equals("v1")) {
                v1 = pair[1].trim();
            }
        }
        if (isBlank(ts) || isBlank(v1) || !ts.matches("\\d{1,15}")) {
            return Result.INVALID;
        }
        String id = dataId.matches("[A-Za-z0-9]+") ? dataId.toLowerCase(Locale.ROOT) : dataId;
        String manifest = "id:" + id + ";request-id:" + requestId + ";ts:" + ts + ";";
        byte[] expected = hmac(manifest);
        byte[] received;
        try {
            received = HexFormat.of().parseHex(v1.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException notHex) {
            return Result.INVALID;
        }
        if (!MessageDigest.isEqual(expected, received)) {
            return Result.INVALID;
        }
        long value = Long.parseLong(ts);
        Instant signedAt = value >= MILLISECONDS_THRESHOLD ? Instant.ofEpochMilli(value) : Instant.ofEpochSecond(value);
        Duration age = Duration.between(signedAt, clock.instant()).abs();
        return age.compareTo(tolerance) > 0 ? Result.EXPIRED : Result.VALID;
    }

    /** The v1 that Mercado Pago would send for this manifest; used by the tests and the e2e script. */
    public String sign(String requestId, String dataId, String ts) {
        String id = dataId.matches("[A-Za-z0-9]+") ? dataId.toLowerCase(Locale.ROOT) : dataId;
        return HexFormat.of().formatHex(hmac("id:" + id + ";request-id:" + requestId + ";ts:" + ts + ";"));
    }

    private byte[] hmac(String manifest) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HmacSHA256 is not available", impossible);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public enum Result { VALID, INVALID, EXPIRED, NOT_CONFIGURED }
}
