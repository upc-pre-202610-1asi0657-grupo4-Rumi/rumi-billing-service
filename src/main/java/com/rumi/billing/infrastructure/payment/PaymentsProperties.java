package com.rumi.billing.infrastructure.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * rumi.payments.*: the provider (fake or mercadopago), the frontend the buyer returns to, how long a checkout page
 * accepts payments and the settings of the Mercado Pago adapter. The access token comes only from the environment
 * (MERCADOPAGO_ACCESS_TOKEN) and is never logged.
 *
 * @param provider        fake (default, also when empty) or mercadopago
 * @param frontendBaseUrl base URL of the frontend; the buyer returns to {@code <it>/building/<id>/billing/result}
 * @param checkoutTtl     how long a checkout page accepts payments; another request in that time reuses it
 * @param mercadopago     settings of the Mercado Pago adapter
 */
@ConfigurationProperties(prefix = "rumi.payments")
public record PaymentsProperties(String provider, String frontendBaseUrl, Duration checkoutTtl,
                                 MercadoPago mercadopago) {

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    public PaymentsProperties {
        provider = provider == null || provider.isBlank() ? "fake" : provider.trim().toLowerCase(Locale.ROOT);
        frontendBaseUrl = frontendBaseUrl == null || frontendBaseUrl.isBlank()
                ? "http://localhost:4200" : frontendBaseUrl.replaceAll("/+$", "");
        checkoutTtl = Objects.requireNonNullElse(checkoutTtl, Duration.ofMinutes(30));
        mercadopago = Objects.requireNonNullElseGet(mercadopago,
                () -> new MercadoPago(null, null, null, null, null, null, null));
    }

    /**
     * Whether preferences ask Mercado Pago for auto_return. MERCADOPAGO_AUTO_RETURN wins when it is set (true or
     * false); when it is not set, auto_return is on only if the frontend is a public HTTPS URL, because Mercado Pago
     * answers 400 invalid_auto_return to a localhost back URL (checked in the sandbox).
     */
    public boolean autoReturn() {
        return mercadopago.autoReturn() != null ? mercadopago.autoReturn() : isPublicHttps(frontendBaseUrl);
    }

    /** True when auto_return was not set and was turned off because the frontend is not a public HTTPS URL. */
    public boolean autoReturnTurnedOffForTheFrontend() {
        return mercadopago.autoReturn() == null && !isPublicHttps(frontendBaseUrl);
    }

    /**
     * An https URL whose host is not localhost, a *.localhost or *.local name, or a loopback, private or link-local
     * IP. Only literals are checked: no name is resolved.
     */
    static boolean isPublicHttps(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || host.isBlank()) {
            return false;
        }
        host = host.toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")
                || host.startsWith("[")) {
            return false;
        }
        if (IPV4.matcher(host).matches()) {
            String[] octets = host.split("\\.");
            int first = Integer.parseInt(octets[0]);
            int second = Integer.parseInt(octets[1]);
            return !(first == 0 || first == 10 || first == 127 || (first == 169 && second == 254)
                    || (first == 172 && second >= 16 && second <= 31) || (first == 192 && second == 168));
        }
        return true;
    }

    /**
     * @param accessToken         access token of the seller (MERCADOPAGO_ACCESS_TOKEN); test credentials for the demo
     * @param baseUrl             API of Mercado Pago; tests point it to a local stub
     * @param checkoutUrl         sandbox (sandbox_init_point) or production (init_point)
     * @param autoReturn          send the buyer back to the frontend at once after an approved payment; null (not
     *                            set) decides from the frontend URL, see {@link PaymentsProperties#autoReturn()}
     * @param statementDescriptor text on the statement of the buyer
     * @param connectTimeout      to open the connection to Mercado Pago
     * @param readTimeout         to wait for its answer
     */
    public record MercadoPago(String accessToken, String baseUrl, String checkoutUrl, Boolean autoReturn,
                              String statementDescriptor, Duration connectTimeout, Duration readTimeout) {

        public MercadoPago {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://api.mercadopago.com" : baseUrl;
            checkoutUrl = checkoutUrl == null || checkoutUrl.isBlank()
                    ? "sandbox" : checkoutUrl.trim().toLowerCase(Locale.ROOT);
            statementDescriptor = statementDescriptor == null || statementDescriptor.isBlank()
                    ? "RUMI" : statementDescriptor;
            connectTimeout = Objects.requireNonNullElse(connectTimeout, Duration.ofSeconds(3));
            readTimeout = Objects.requireNonNullElse(readTimeout, Duration.ofSeconds(10));
        }

        /** The same settings with auto_return decided. */
        public MercadoPago withAutoReturn(boolean value) {
            return new MercadoPago(accessToken, baseUrl, checkoutUrl, value, statementDescriptor, connectTimeout,
                    readTimeout);
        }

        /** Never prints the token. */
        @Override
        public String toString() {
            return "MercadoPago[baseUrl=" + baseUrl + ", checkoutUrl=" + checkoutUrl + ", autoReturn=" + autoReturn
                    + ", accessToken=" + (accessToken == null || accessToken.isBlank() ? "<none>" : "<set>") + "]";
        }
    }
}
