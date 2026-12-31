CREATE TABLE inventory (
    sku       text PRIMARY KEY,
    available int NOT NULL
);

CREATE TABLE reservation (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id   text NOT NULL,
    sku        text NOT NULL,
    qty        int NOT NULL,
    status     text NOT NULL,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO inventory (sku, available) VALUES ('LIP-01', 100), ('SER-01', 100), ('MAS-01', 100);
