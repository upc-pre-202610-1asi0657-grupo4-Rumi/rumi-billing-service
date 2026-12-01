-- Schema of billingdb, the database of the Billing bounded context (called "SubscriptionsDB" in the report).
-- It is loaded by the PostgreSQL container of the tests and by deploy/postgres/init in rumi-backend.
-- Hibernate only validates it (ddl-auto=validate).

CREATE TABLE plans (
    id            uuid          PRIMARY KEY,
    code          varchar(20)   NOT NULL UNIQUE,
    name          varchar(60)   NOT NULL,
    billing_cycle varchar(10)   NOT NULL CHECK (billing_cycle IN ('MONTHLY', 'ANNUAL')),
    price         numeric(10,2) NOT NULL CHECK (price > 0),
    currency      char(3)       NOT NULL,
    sensor_limit  integer       NOT NULL CHECK (sensor_limit > 0)
);

CREATE TABLE subscriptions (
    id          uuid        PRIMARY KEY,
    owner_id    uuid        NOT NULL,   -- user of IAM, no foreign key across services
    building_id uuid        NOT NULL,   -- building of Building, no foreign key across services
    plan_id     uuid        NOT NULL REFERENCES plans (id),
    status      varchar(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    starts_at   timestamp,
    expires_at  timestamp,
    created_at  timestamp   NOT NULL
);
-- A building has at most one open subscription.
CREATE UNIQUE INDEX uq_subscriptions_open_building ON subscriptions (building_id)
    WHERE status IN ('PENDING_PAYMENT', 'ACTIVE');
CREATE INDEX idx_subscriptions_owner ON subscriptions (owner_id);

-- Checkout pages created at the payment provider (Mercado Pago Checkout Pro). The id is the external reference sent
-- to the provider; amount is the price of the plan when the page was created, which the confirmation checks.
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

-- Payments confirmed by the provider. Billing never receives card data: the buyer pays on the page of the provider.
-- A payment of the provider is stored once (unique per provider), which makes the confirmation idempotent.
CREATE TABLE payments (
    id                  uuid          PRIMARY KEY,
    subscription_id     uuid          NOT NULL REFERENCES subscriptions (id),
    amount              numeric(10,2) NOT NULL,
    currency            char(3)       NOT NULL,
    status              varchar(10)   NOT NULL CHECK (status IN ('APPROVED', 'REJECTED')),
    provider            varchar(15)   NOT NULL CHECK (provider IN ('FAKE', 'MERCADOPAGO')),
    provider_payment_id varchar(64)   NOT NULL,
    payment_method      varchar(30),
    created_at          timestamp     NOT NULL,
    UNIQUE (provider, provider_payment_id)
);
CREATE INDEX idx_payments_subscription ON payments (subscription_id, created_at DESC);

-- Transactional outbox (T10b, same pattern as rumi-iam-service). SubscriptionChanged and PaymentRecorded are written
-- in the same transaction as the change of the subscription and published later by the relay to rumi.billing.events.
-- No personal data in the payloads (ids, plan, status, amounts). Published and failed rows are deleted after 7 days.
CREATE TABLE outbox_events (
    id              uuid          PRIMARY KEY,
    event_id        uuid          NOT NULL UNIQUE,
    aggregate_id    uuid          NOT NULL,
    event_type      varchar(100)  NOT NULL,
    payload         jsonb         NOT NULL,
    occurred_at     timestamp     NOT NULL,
    published_at    timestamp,
    attempts        integer       NOT NULL DEFAULT 0,
    last_error      varchar(1000),
    next_attempt_at timestamp     NOT NULL,
    failed_at       timestamp
);
CREATE INDEX outbox_events_pending_idx ON outbox_events (next_attempt_at)
    WHERE published_at IS NULL AND failed_at IS NULL;
CREATE INDEX outbox_events_published_at_idx ON outbox_events (published_at)
    WHERE published_at IS NOT NULL;
CREATE INDEX outbox_events_failed_at_idx ON outbox_events (failed_at)
    WHERE failed_at IS NOT NULL;

-- Events of other services already applied, by eventId (delivered at least once).
CREATE TABLE processed_events (
    event_id     uuid         PRIMARY KEY,
    event_type   varchar(100) NOT NULL,
    processed_at timestamp    NOT NULL
);

-- Local copy of the name and administrator of each building (T10b), fed by BuildingRegistered (and, from T10d,
-- BuildingAdministratorChanged), for the platform list of subscriptions. updated_at is when the event occurred.
CREATE TABLE building_directory (
    building_id      uuid         PRIMARY KEY,
    name             varchar(150) NOT NULL,
    administrator_id uuid         NOT NULL,
    updated_at       timestamp    NOT NULL
);

-- Reference data. Prices and sensor limits are assumptions of the team.
-- Prices in PEN with IGV included; hardware and installation are quoted separately.
INSERT INTO plans (id, code, name, billing_cycle, price, currency, sensor_limit) VALUES
  ('0b5c0f3e-4c5a-4f0e-9a51-2a6f2f7b1001', 'MONTHLY', 'Plan mensual', 'MONTHLY',  199.00, 'PEN', 10),
  ('0b5c0f3e-4c5a-4f0e-9a51-2a6f2f7b1002', 'ANNUAL',  'Plan anual',   'ANNUAL',  1990.00, 'PEN', 10);
