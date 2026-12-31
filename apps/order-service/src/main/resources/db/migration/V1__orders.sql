CREATE TABLE orders (
    order_id         text PRIMARY KEY,
    channel          text NOT NULL,
    channel_order_id text NOT NULL,
    member_id        text NOT NULL,
    status           text NOT NULL,
    total            numeric(12, 2) NOT NULL,
    auth_id          text,
    oms_order_id     text,
    updated_at       timestamptz NOT NULL DEFAULT now()
);
