-- Three schemas stand in for three services; in production they would be separate.
CREATE SCHEMA catalog;
CREATE SCHEMA assignment;
CREATE SCHEMA tracking;

CREATE TABLE catalog.offer (
    offer_id     text PRIMARY KEY,
    name         text NOT NULL,
    spend_target numeric(12, 2) NOT NULL,
    window_start date NOT NULL,
    window_end   date NOT NULL,
    payout_date  date NOT NULL
);

CREATE TABLE catalog.reward (
    reward_id text PRIMARY KEY,
    offer_id  text NOT NULL REFERENCES catalog.offer,
    type      text NOT NULL,
    amount    numeric(12, 2) NOT NULL
);

CREATE TABLE catalog.registration (
    enrollment_id text NOT NULL,
    member_id     text NOT NULL,
    offer_id      text NOT NULL
);

CREATE TABLE assignment.audience (
    member_id   text NOT NULL,
    offer_id    text NOT NULL,
    source_file text NOT NULL,
    loaded_at   timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE assignment.offer_enrollment (
    enrollment_id text PRIMARY KEY,
    member_id     text NOT NULL,
    offer_id      text NOT NULL,
    status        text NOT NULL,
    enrolled_at   timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE tracking.reward_tracking (
    enrollment_id     text PRIMARY KEY,
    member_id         text NOT NULL,
    offer_id          text NOT NULL,
    tracked_spend     numeric(12, 2) NOT NULL DEFAULT 0,
    target_reached_at timestamptz,
    payout_status     text NOT NULL DEFAULT 'PENDING',
    paid_at           timestamptz
);

INSERT INTO catalog.offer VALUES
    ('SPEND100', 'Spend 100, get 15', 100.00, '2026-12-01', '2027-03-31', '2027-04-15');
INSERT INTO catalog.reward VALUES ('CREDIT15', 'SPEND100', 'STORE_CREDIT', 15.00);
