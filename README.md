# rumi-billing-service

Billing service of **Rumi**, the structural monitoring platform by Kuntur Labs.

| | |
|---|---|
| Bounded context | Billing |
| Port | `8087` |
| Gateway routes | `/api/v1/subscriptions/**`, `/api/v1/payments/**` (building administrators); `/api/v1/platform/subscriptions/**` (platform staff) |
| Payments | Mercado Pago Checkout Pro (hosted page); **no card data reaches Billing** |
| Base package | `com.rumi.billing` |
| Database | PostgreSQL `billingdb` (in-memory H2 with the `dev` profile) |

## Purpose

Lets the administrator of a building choose a subscription plan (US05), see the status of the subscription and its
payment history (US07) and pay it online with Mercado Pago Checkout Pro (US24). Choosing a plan creates the
subscription as `PENDING_PAYMENT`; an approved payment activates it, renews it or reactivates it.

The report calls this database "SubscriptionsDB"; it is `billingdb`, the same way IAM uses `iamdb`.

## Origin

New service. It has no code in the modular monolith
[`rumi-backend`](https://github.com/upc-pre-202610-1asi0657-grupo4-Rumi/rumi-backend); it is one of the
bounded contexts of the target architecture defined when the monolith was decomposed.

## Endpoints

Every route needs the token of an administrator. The API gateway validates it, restricts both prefixes to the
`ADMINISTRATOR` role and passes `X-User-Id`, `X-Role` and `X-Building-Id` (the buildings of the token) to the service.
The service checks them again (defence in depth): a missing or malformed `X-User-Id` gives `401`, a role other than
`ADMINISTRATOR` gives `403`. Choosing a plan and paying need the building in `X-Building-Id`.

| Verb | Path | Description | Request | Response | User story | Status |
|---|---|---|---|---|---|---|
| GET | `/api/v1/subscriptions/plans` | List the subscription plans | none | `200` `PlanResponse[]` | US05 | implemented |
| POST | `/api/v1/subscriptions` | Choose a plan for a building | `ChooseSubscriptionRequest` | `201` `SubscriptionResponse` + `Location` | US05 | implemented |
| GET | `/api/v1/subscriptions?buildingId={id}` | List the subscriptions of a building, newest first | none | `200` `SubscriptionResponse[]` | US07 | implemented |
| GET | `/api/v1/subscriptions/{subscriptionId}` | Read a subscription: plan, status, expiry | none | `200` `SubscriptionResponse` | US07 | implemented |
| GET | `/api/v1/subscriptions/{subscriptionId}/payments` | List the payments of a subscription, newest first | none | `200` `PaymentResponse[]` | US07 | implemented |
| POST | `/api/v1/subscriptions/{subscriptionId}/checkout` | Create (or reuse) the Checkout Pro page to pay the subscription | none | `201` / `200` `CheckoutResponse` | US24 | implemented |
| POST | `/api/v1/subscriptions/{subscriptionId}/checkout/confirm` | Confirm the payment the administrator comes back with | `ConfirmPaymentRequest` | `200` / `202` `PaymentConfirmationResponse` | US24 | implemented |
| GET | `/api/v1/subscriptions/health` | Check that the service is running | none | `200` `HealthResponse` | none | skeleton |
| GET | `/api/v1/platform/subscriptions?status={status}&buildingId={id}&page=0&size=20` | Search subscriptions by current status and/or building | none | `200` paged `PlatformSubscriptionPageResponse` | T10d | implemented |
| GET | `/api/v1/platform/subscriptions/{subscriptionId}` | Read a platform subscription and building directory details | none | `200` `PlatformSubscriptionResponse` | T10d | implemented |
| PATCH | `/api/v1/platform/subscriptions/{subscriptionId}` | Extend expiry or cancel with an audited reason | `PlatformSubscriptionCorrectionRequest` | `200` `PlatformSubscriptionResponse` | T10d | implemented |

Platform subscription reads are available to `PLATFORM_ADMIN` and `PLATFORM_SUPPORT`; corrections require
`PLATFORM_ADMIN`. The gateway derives `X-User-Id` and `X-Role` from the bearer token. A correction requires a reason
between 10 and 500 characters. Extending sends `expiresAt` and must move an active subscription's expiry forward.
Cancellation sends `cancel: true`, `confirm: true` and `confirmTarget` equal to the subscription id in the path.
Successful corrections publish the updated `billing.subscription.changed` event via the transactional outbox with
the actor, reason, correction type and previous expiry; IAM records it in the platform audit.

```json
PATCH /api/v1/platform/subscriptions/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d
{"reason":"Approved support ticket 1240","expiresAt":"2027-01-20T12:00:00Z"}

PATCH /api/v1/platform/subscriptions/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d
{"reason":"Approved support ticket 1241","cancel":true,"confirm":true,
 "confirmTarget":"9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"}
```

Implemented functional endpoints: 10. Skeleton endpoints: 1. `POST /api/v1/payments` (card data) was removed.

### Plans (US05)

```json
GET /api/v1/subscriptions/plans
200 OK
[
  {"id": "0b5c0f3e-4c5a-4f0e-9a51-2a6f2f7b1001", "code": "MONTHLY", "name": "Plan mensual",
   "billingCycle": "MONTHLY", "price": 199.00, "currency": "PEN", "sensorLimit": 10},
  {"id": "0b5c0f3e-4c5a-4f0e-9a51-2a6f2f7b1002", "code": "ANNUAL", "name": "Plan anual",
   "billingCycle": "ANNUAL", "price": 1990.00, "currency": "PEN", "sensorLimit": 10}
]
```

Plans are reference data created by [`docs/schema.sql`](docs/schema.sql) (and `db/dev-plans.sql` in the `dev`
profile):

| Plan | Price (PEN, IGV included) | Sensors |
|---|---|---|
| `MONTHLY` | 199.00 per month | 10 |
| `ANNUAL` | 1990.00 per year | 10 |

Hardware and installation are quoted separately. The model has no tax field: the price already includes IGV.
`sensorLimit` is informative for now; no service enforces it yet.

The seed only runs when the database is created. To update a database created with the earlier prices
(149.00 / 1490.00 PEN, 20 sensors):

```sql
UPDATE plans SET price = 199.00, sensor_limit = 10 WHERE code = 'MONTHLY';
UPDATE plans SET price = 1990.00, sensor_limit = 10 WHERE code = 'ANNUAL';
```

### Choose a plan (US05)

```json
POST /api/v1/subscriptions
{
  "buildingId": "3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b",
  "planCode": "MONTHLY"
}
```

```json
201 Created
Location: /api/v1/subscriptions/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d
{
  "id": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
  "buildingId": "3f1a2b3c-4d5e-4f60-8a7b-9c0d1e2f3a4b",
  "plan": {"id": "0b5c0f3e-4c5a-4f0e-9a51-2a6f2f7b1001", "code": "MONTHLY", "...": "..."},
  "status": "PENDING_PAYMENT",
  "startsAt": null,
  "expiresAt": null,
  "createdAt": "2026-11-21T15:00:00Z"
}
```

- An unknown plan code gives `404`; a building that is not in the token of the administrator (`X-Building-Id`)
  gives `403`.
- A building has **one open subscription** at most (`PENDING_PAYMENT` or `ACTIVE`): choosing again gives `409`. It is
  checked by the application and, in PostgreSQL, by the partial unique index `uq_subscriptions_open_building`.
- If the open subscription of the building is `ACTIVE` but its expiry has passed, it is stored as `EXPIRED` at that
  moment and the new subscription is created.

### Subscription status and payment history (US07)

`GET /api/v1/subscriptions?buildingId={id}` lists every subscription of the building, the open one first, then its
history (expired or cancelled), each with its status as of now. The frontend uses it to find the subscription again
after signing in or in a new tab. Any administrator of the building (in its token) reads them, not only the one who
chose the plan; a building not in the token gets `403` before anything is read, and a building that never chose a
plan gets `[]`. `buildingId` missing or not a UUID: `400`.

`GET /api/v1/subscriptions/{subscriptionId}` answers the `SubscriptionResponse` above with `status`, `startsAt` and
`expiresAt`. `GET .../payments` lists every attempt, approved or rejected, newest first:

```json
200 OK
[
  {"id": "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f", "subscriptionId": "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
   "amount": 199.00, "currency": "PEN", "status": "APPROVED", "provider": "MERCADOPAGO",
   "providerPaymentId": "1325438765", "paymentMethod": "visa", "paidAt": "2026-11-21T15:05:00Z"}
]
```

- A subscription of another administrator gets the same `404` as one that does not exist.
- There is no scheduler yet: an `ACTIVE` subscription whose `expiresAt` has passed is **reported** as `EXPIRED`
  when it is read (computed from the clock), and stored as `EXPIRED` only when its building chooses a new plan.
- `paidAt` is when Billing confirmed the payment, also for rejected ones. There is no card data.

### Online payment with Mercado Pago Checkout Pro (US24)

**Billing never receives card data.** The administrator pays on the hosted page of Mercado Pago (card, Yape and the
other methods of the account); Billing only creates that page and then reads the payment back from Mercado Pago.

1. The frontend (`/building/:id/billing`, "Actualizar plan") chooses a plan if the building has none
   (`POST /api/v1/subscriptions`) and then asks for the checkout page:

   ```json
   POST /api/v1/subscriptions/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d/checkout        (no body)
   201 Created
   {"checkoutId": "5c8e1d2a-3b4f-4a6c-9d7e-0f1a2b3c4d5e",
    "checkoutUrl": "https://sandbox.mercadopago.com.pe/checkout/v1/redirect?pref_id=123456789-abcd",
    "amount": 199.00, "currency": "PEN", "expiresAt": "2026-11-29T15:30:00Z"}
   ```

   - The price is the one of the plan in the database, in PEN; the request has no body, so the client cannot send
     a price. The preference carries `external_reference` = `checkoutId`, `back_urls` to
     `${FRONTEND_BASE_URL}/building/<building id>/billing/result` and expires in 30 minutes.
   - Another request within those 30 minutes answers `200` with the same open checkout (no second preference).
2. The frontend redirects the browser to `checkoutUrl`. After paying, Mercado Pago sends it back to
   `/building/:id/billing/result?status=...&payment_id=...&external_reference=...`.
3. The frontend confirms the payment id (the `status` of that URL is **not** trusted):

   ```json
   POST /api/v1/subscriptions/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d/checkout/confirm
   {"paymentId": "1325438765"}
   200 OK
   {"status": "APPROVED",
    "payment": {"id": "1c2d3e4f-...", "subscriptionId": "9a8b7c6d-...", "amount": 199.00, "currency": "PEN",
                "status": "APPROVED", "provider": "MERCADOPAGO", "providerPaymentId": "1325438765",
                "paymentMethod": "visa", "paidAt": "2026-11-29T15:05:00Z"},
    "subscription": {"id": "9a8b7c6d-...", "status": "ACTIVE", "expiresAt": "2026-12-29T15:05:00Z", "...": "..."}}
   ```

   Billing reads the payment from Mercado Pago (`GET /v1/payments/{id}`) and checks that its `external_reference`
   is a checkout of **this** subscription, with the same amount and currency. Then:

   | Payment at Mercado Pago | Answer | Effect |
   |---|---|---|
   | `approved` | `200`, `APPROVED` | Activates a subscription pending payment, renews an active one from its expiry, restarts an expired one from now; the checkout becomes `PAID` |
   | `rejected` / `cancelled` | `200`, `REJECTED` | Recorded in the history; the subscription does not change |
   | `pending` / `in_process` | `202`, `PENDING` | Nothing is stored; the frontend can confirm again later |
   | `refunded` / `charged_back`, or another reference, amount or currency | `409` | Nothing changes (logged with ids only) |
   | Unknown payment id | `422` | Nothing changes |

   - **Idempotent:** a payment of Mercado Pago is stored once (`UNIQUE (provider, provider_payment_id)`), so the same
     `paymentId` sent again answers the stored result and never renews twice. Payments of the same subscription are
     serialized by a row lock; a concurrent duplicate is caught on the unique index.
   - Only an administrator whose token carries the building of the subscription (`X-Building-Id`) can create or
     confirm a checkout; anyone else gets `404`.
- Cycles use calendar months in UTC: 31 January + 1 month = 28 (or 29) February.
- A cancelled or replaced subscription cannot be paid (`409`).

## Integración con Mercado Pago

### Adapters (`rumi.payments.provider`, `PAYMENTS_PROVIDER`)

| Provider | Use | Adapter |
|---|---|---|
| `fake` | **Default** of the app, the tests and Docker Compose, also when empty. Nothing is charged: the checkout URL goes straight back to the frontend as an approved payment (`payment_id=fake-<checkout id>`); `fake-rejected-<checkout id>` and `fake-pending-<checkout id>` play the other outcomes. It keeps the checkouts in memory (lost on restart) | `FakePaymentGateway` |
| `mercadopago` | Checkout Pro REST API: `POST /checkout/preferences` (with `X-Idempotency-Key` = checkout id) and `GET /v1/payments/{id}` | `MercadoPagoPaymentGateway` |

The adapter uses Spring `RestClient` instead of the official Java SDK: the SDK keeps the access token in a static
global (`MercadoPagoConfig.setAccessToken`) and brings its own HTTP client, while two calls are enough here and
`RestClient` gives explicit timeouts (3 s to connect, 10 s for the answer) and a base URL that the tests point to a
local stub. 401, 403 and 400 from Mercado Pago are answered `502` (misconfigured); 429, 5xx or no answer, `503`
(try again). The access token, the `Authorization` header and the bodies are never logged.

### How to turn it on

| Variable | Default | Effect |
|---|---|---|
| `PAYMENTS_PROVIDER` | `fake` | `fake` or `mercadopago` |
| `MERCADOPAGO_ACCESS_TOKEN` | empty | Access token of the seller (test credentials for the demo); **required** with `mercadopago`, the service does not start without it |
| `MERCADOPAGO_CHECKOUT_URL` | `sandbox` | `sandbox` returns `sandbox_init_point`, `production` returns `init_point` |
| `MERCADOPAGO_AUTO_RETURN` | not set | `true` or `false` wins. Not set (or empty): on only when `FRONTEND_BASE_URL` is a public HTTPS URL (see below) |
| `FRONTEND_BASE_URL` | `http://localhost:4200` | Base of the return URL `/building/<id>/billing/result` |
| `MERCADOPAGO_WEBHOOK_SECRET` | empty | Secret key of the *Webhooks* section; without it the webhook answers `401` (see "Signed webhook") |

**auto_return and localhost.** With `auto_return` Mercado Pago sends the buyer back to the frontend at once after an
approved payment, but it does not accept a local back URL: checked in the sandbox on 2026-11-29, a preference with
`auto_return` and `http://localhost:4200/...` back URLs answers `400 invalid_auto_return` ("back_url.success must be
defined"), which Billing would turn into a `502` for every checkout; the same preference without `auto_return` is created
(`201`, checkout on `sandbox.mercadopago.com.pe`). So when `MERCADOPAGO_AUTO_RETURN` is not set,
Billing turns `auto_return` off unless `FRONTEND_BASE_URL` is `https` with a public host (not `localhost`,
`*.localhost`, `*.local`, loopback or private IPs) and logs a `WARN` at startup (without the URL or the token). The
buyer then comes back with the "Volver al sitio" button of the checkout page, to the same return URL. To keep
`auto_return` in the demo, expose the frontend on a public HTTPS URL (for example a tunnel) and set
`FRONTEND_BASE_URL` to it.

**The access token goes only in the environment** (`deploy/.env`, which is not versioned); never in the code, in
`application.yml` or in `.env.example`. `MERCADOPAGO_PUBLIC_KEY` is **not** used by Billing: Checkout Pro by redirect
does not need it. It is only for Mercado Pago Bricks or the JavaScript SDK in the frontend.

### How to test it

- Unit tests (no network, no credentials): `MercadoPagoPaymentGatewayTest` (the preference body, the idempotency
  key, the bearer token, every status and error, timeouts, against a local HTTP stub), `FakePaymentGatewayTest`,
  `PaymentsConfigurationTest`, `CheckoutApplicationServiceTest` (building check, reuse, approved, rejected, pending,
  the same payment twice, wrong reference, amount or currency, cancelled or replaced subscription).
- `CheckoutFlowIntegrationTest` (PostgreSQL): the whole flow with the fake, one renewal for the same payment, the old
  card endpoint gone and no column that could hold card data. The Cucumber feature `online-payment.feature` too.
- With Docker Compose and the fake: `rumi-backend/deploy/scripts/e2e-billing-checkout.sh`.
- In the sandbox of Mercado Pago (`PAYMENTS_PROVIDER=mercadopago` with test credentials): create the checkout,
  open `checkoutUrl` **with a test buyer** (Mercado Pago > Tus integraciones > Cuentas de prueba; not your real
  account) and pay with a test card of Peru from the Mercado Pago documentation. The **holder name** decides the
  outcome: `APRO` approved, `OTHE` rejected, `CONT` pending (others in the documentation). Then confirm the
  `payment_id` of the return URL.
- **Yape stays pending in the sandbox** (it needs a test flow of its own; backlog).
- One preference against the sandbox, without paying anything (test credentials only; prints the HTTP status, the
  preference id and the host of the checkout URL, never the token):
  `MP_CHECK_ACCESS_TOKEN=<test token> ./mvnw -q test -Dtest=MercadoPagoSandboxCheck -Dsurefire.failIfNoSpecifiedTests=false`
  (`MP_CHECK_AUTO_RETURN=true|false` forces `auto_return`; by default it is decided as for an `http://localhost`
  frontend, that is, off).

### Signed webhook

The payment is confirmed when the administrator comes back to the frontend (`checkout/confirm`) and also when Mercado
Pago notifies it. The webhook covers a pending payment that is approved later and a tab closed before coming back.

- `POST /api/v1/payments/webhooks/mercadopago?data.id=<payment id>&type=payment`, a **public route** of the gateway
  (no JWT). Every notification must carry `x-signature: ts=<ts>,v1=<hex>` and `x-request-id`.
- `v1` is the HMAC-SHA256 of `id:<data.id>;request-id:<x-request-id>;ts:<ts>;` with `MERCADOPAGO_WEBHOOK_SECRET`
  (an alphanumeric `data.id` is signed in lower case). It is compared in constant time, and a `ts` older or newer than
  5 minutes (`rumi.payments.webhook.tolerance`) is refused, so a captured notification cannot be replayed.
- The body is never trusted: Billing reads the payment with `GET /v1/payments/{id}`, finds its checkout by the
  external reference and applies the same idempotent confirmation as `checkout/confirm`. The same payment notified
  twice, or notified and confirmed by the buyer, is applied once.

| Case | Answer |
|---|---|
| Valid signature, payment approved or rejected of a checkout of Rumi | `200` (applied, or already applied) |
| Valid signature, payment pending or refunded, not of a checkout of Rumi, or another amount or currency | `200`, nothing stored |
| Valid signature, notification of another type (for example `merchant_order`) | `200`, ignored |
| Signature missing, wrong, of another payment, older than 5 minutes, or `MERCADOPAGO_WEBHOOK_SECRET` not set | `401` |
| Mercado Pago does not know the payment id | `422` |
| Mercado Pago did not answer | `503` (Mercado Pago retries the notification) |

**How to turn it on.** In the application of Mercado Pago, section *Webhooks*: URL
`https://<public API domain>/api/v1/payments/webhooks/mercadopago`, event *Pagos*. Copy the *secret key* it shows to
`MERCADOPAGO_WEBHOOK_SECRET` (only in the environment, never in a file). Without it every notification answers `401`
and payments are still confirmed when the buyer comes back. Mercado Pago needs a public HTTPS URL, so it can be
tested end to end only on the AWS deployment.

### Limits

- No webhook yet (above): a pending payment is applied only when the frontend confirms it again.
- Changing the plan of an active subscription is not supported (`409` when choosing again; backlog).
- The fake forgets its checkouts on restart; a payment id of a checkout created before the restart is unknown (`422`).
- No refunds from Rumi; a payment refunded at Mercado Pago before it is confirmed is not applied (`409`).

### Databases created before this change

T10b (outbox, processed events and directory of buildings): apply the three `CREATE TABLE` of `outbox_events`,
`processed_events` and `building_directory` (with their indexes) from [`docs/schema.sql`](docs/schema.sql). Buildings
registered before T10b are not in `building_directory` until Building publishes them again (see the backfill in the
README of `rumi-building-service`).

The card columns are dropped (the payments of the simulated gateway are test data):

```sql
CREATE TABLE checkouts (
    id              uuid          PRIMARY KEY,
    subscription_id uuid          NOT NULL REFERENCES subscriptions (id),
    provider        varchar(15)   NOT NULL CHECK (provider IN ('FAKE', 'MERCADOPAGO')),
    preference_id   varchar(100)  NOT NULL,
    checkout_url    varchar(500)  NOT NULL,
    amount          numeric(10,2) NOT NULL,
    currency        char(3)       NOT NULL,
    status          varchar(10)   NOT NULL CHECK (status IN ('OPEN', 'PAID')),
    created_at      timestamp     NOT NULL,
    expires_at      timestamp     NOT NULL
);
CREATE INDEX idx_checkouts_subscription ON checkouts (subscription_id, created_at DESC);
ALTER TABLE payments DROP COLUMN card_brand, DROP COLUMN card_last4, DROP COLUMN idempotency_key;
ALTER TABLE payments RENAME COLUMN gateway_reference TO provider_payment_id;
ALTER TABLE payments ADD COLUMN provider varchar(15) NOT NULL DEFAULT 'FAKE'
    CHECK (provider IN ('FAKE', 'MERCADOPAGO'));
ALTER TABLE payments ALTER COLUMN provider DROP DEFAULT;
ALTER TABLE payments ADD COLUMN payment_method varchar(30);
ALTER TABLE payments ADD UNIQUE (provider, provider_payment_id);
```

### Errors

Every error is an RFC 7807 problem detail (`application/problem+json`). Validation errors list the fields in `errors`;
rejected values are never echoed back.

| Status | When |
|---|---|
| `400` | Invalid data (`errors` map), malformed body, id or payment id |
| `401` | No valid `X-User-Id` header: the request did not come through the gateway |
| `403` | `X-Role` is not `ADMINISTRATOR`, or the building is not in its token when choosing a plan |
| `404` | Unknown plan, or a subscription that does not exist, belongs to another administrator or whose building is not in the token |
| `409` | The building already has an open subscription; the subscription is cancelled or replaced; the payment does not match a checkout of the subscription or was refunded |
| `422` | Mercado Pago does not know the payment id |
| `502` | Mercado Pago refused the request of Billing (credentials) |
| `503` | Mercado Pago did not answer; try again |

> **Billing trusts the gateway headers.** The gateway removes any `X-User-Id` and `X-Role` sent by a client and sets
> them from a valid token, so in a real deployment Billing must only be reachable through the gateway.

## Events (T10b)

Billing publishes through a **transactional outbox** (same pattern as `rumi-iam-service`): each event is written in
`outbox_events` in the transaction that changes the subscription, and a relay publishes it to RabbitMQ with publisher
confirms, backoff and up to 10 attempts. An event that no queue receives (mandatory) stays in the outbox until its
consumer has bound its queue. No personal data and no card data in the payloads.

| Event | Exchange / routing key | When | Consumers |
|---|---|---|---|
| `SubscriptionChanged` | `rumi.billing.events` / `billing.subscription.changed` | A plan is chosen (`PENDING_PAYMENT`), a payment activates or renews it (`ACTIVE`), or an expired one is stored as `EXPIRED` | IAM (`user_subscriptions`, audit), Building (`building_subscriptions`) |
| `PaymentRecorded` | `rumi.billing.events` / `billing.payment.recorded` | A payment confirmed by the provider is stored (`APPROVED` or `REJECTED`) | IAM (audit timeline of the owner) |
| `BuildingRegistered` (consumed) | `rumi.building-management.events` / `building-management.building.registered`, queue `rumi.billing.building-registered` (+ `.dlq`) | A building is registered | Billing keeps `building_directory` (name and administrator), for the platform list of subscriptions (T10d) |

```json
{"eventId": "5b1d...", "subscriptionId": "9e2f...", "buildingId": "3f1a...", "ownerId": "7d3c...",
 "planCode": "MONTHLY", "status": "ACTIVE", "startsAt": "2026-11-29T15:02:00Z",
 "expiresAt": "2026-12-29T15:02:00Z", "occurredAt": "2026-11-29T15:02:00Z"}
```

```json
{"eventId": "6c2e...", "paymentId": "a1b2...", "subscriptionId": "9e2f...", "buildingId": "3f1a...",
 "ownerId": "7d3c...", "amount": 199.00, "currency": "PEN", "status": "APPROVED", "provider": "MERCADOPAGO",
 "method": "visa", "occurredAt": "2026-11-29T15:02:00Z"}
```

- An active subscription that reaches `expiresAt` is not stored as expired at once (there is no scheduler), so the
  consumers compute "active" as `status = ACTIVE` and `expiresAt` in the future.
- `building_directory` is idempotent by `eventId` (`processed_events`) and an older event never overwrites a newer
  one. A message without `name` or malformed goes to the dead letter queue. `BuildingAdministratorChanged` arrives with
  T10d.
- Published and failed outbox rows are deleted after `OUTBOX_RETENTION` (7 days).

## Known limitations

- **Only the token is checked.** Choosing a plan and paying check that the building is in the token of the
  administrator; Billing does not call Building to check that it exists. Reading a subscription still checks the
  owner (T11 moves it to the building).
- No scheduler moves `ACTIVE` subscriptions to `EXPIRED` or sends renewal reminders.
- No endpoint cancels a subscription yet (the `CANCELLED` status exists in the model and the schema).

## API documentation

- Swagger UI: <http://localhost:8087/swagger-ui.html> (every response code has an example)
- OpenAPI spec: <http://localhost:8087/v3/api-docs>
- Exported spec: [`docs/openapi.json`](docs/openapi.json)
- Database schema: [`docs/schema.sql`](docs/schema.sql)

## Run

Requirements: JDK 21 (the Maven wrapper is included; use `mvnw.cmd` on Windows).

Without any infrastructure, on an in-memory H2 database seeded with the two plans:

```sh
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
curl -H "X-User-Id: 7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f" -H "X-Role: ADMINISTRATOR" \
     http://localhost:8087/api/v1/subscriptions/plans
```

H2 has no partial index, so in `dev` the "one open subscription per building" rule is enforced by the application
only. In `dev` there is no RabbitMQ: the outbox relay and the listener are off.

With PostgreSQL (default profile): create `billingdb` and apply [`docs/schema.sql`](docs/schema.sql) first (the
compose file of `rumi-backend` does it).

| Variable | Default |
|---|---|
| `SERVER_PORT` | `8087` |
| `BILLING_DB_URL` | `jdbc:postgresql://localhost:5432/billingdb` |
| `BILLING_DB_USERNAME` | `postgres` |
| `BILLING_DB_PASSWORD` | `postgres` |
| `PAYMENTS_PROVIDER`, `MERCADOPAGO_*`, `FRONTEND_BASE_URL` | see "Integración con Mercado Pago" |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | `localhost`, `5672`, `guest`, `guest` (T10b) |
| `MESSAGING_ENABLED`, `OUTBOX_RELAY_ENABLED`, `OUTBOX_RELAY_INTERVAL`, `OUTBOX_RETENTION` | `true`, `true`, `PT2S`, `P7D` |

Billing does not parse tokens, so it needs no `JWT_SECRET`.

## Test

```sh
./mvnw test
```

Runs the domain and application unit tests, the MockMvc and JPA slice tests, the Mercado Pago adapter against a
local HTTP stub, the end-to-end checkout flow test and
the Cucumber scenarios of [`src/test/resources/features`](src/test/resources/features), tagged `@US05`, `@US07` and
`@US24`. The scenarios are printed to the console and written to `target/cucumber-report.html`.

**Docker must be running.** The JPA tests, the Cucumber scenarios and the context tests share one PostgreSQL 16
container (Testcontainers), created from [`docs/schema.sql`](docs/schema.sql) with Hibernate in `validate` mode, so the
build fails if the schema and the JPA entities disagree. `src/test/resources/docker-java.properties` pins Docker API
1.44, which Docker Engine 25 and later accept (Engine 29 rejects the older default of the client).

## Structure

```
com.rumi.billing
├── domain
│   ├── model          Subscription (aggregate root of Payment), Payment, Checkout, Plan, Money, BillingCycle,
│   │                  SubscriptionStatus, PaymentStatus, PaymentProvider
│   ├── repository     PlanRepository, SubscriptionRepository, CheckoutRepository
│   └── service        PaymentGateway (Anti-Corruption Layer port), CheckoutRequest, CheckoutSession,
│                      ProviderPayment and its exceptions
├── application        BillingApplicationService, CheckoutApplicationService, AdministratorContext and the
│                      exceptions
└── infrastructure     OpenAPI and clock configuration
    ├── persistence    JPA entities and repositories
    ├── payment        FakePaymentGateway, MercadoPagoPaymentGateway, PaymentsProperties, configuration
    └── web            subscription, checkout and health endpoints, gateway header resolvers, DTOs,
                       problem details
```

## Follow-ups

- Check the building of the token also when reading a subscription (T11).
- A scheduler that moves `ACTIVE` to `EXPIRED` and sends a renewal reminder through Notification.
- Plan change with an active subscription, real Yape in the sandbox.
- Cancel subscription endpoint.
