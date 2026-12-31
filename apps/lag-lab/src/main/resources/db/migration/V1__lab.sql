CREATE TABLE processed_order (
    order_id     text NOT NULL,
    partner      text NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT now()
);
