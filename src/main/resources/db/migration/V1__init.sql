CREATE TABLE orders (
    id               UUID PRIMARY KEY,
    customer_name    VARCHAR(120)  NOT NULL,
    customer_email   VARCHAR(255)  NOT NULL,
    status           VARCHAR(20)   NOT NULL,
    total_amount     NUMERIC(14,2) NOT NULL,
    idempotency_key  VARCHAR(100),
    version          BIGINT        NOT NULL DEFAULT 0,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Idempotência da API: a mesma Idempotency-Key nunca gera dois pedidos.
CREATE UNIQUE INDEX uq_orders_idempotency_key ON orders (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_orders_status_created ON orders (status, created_at DESC);

CREATE TABLE order_items (
    id          UUID PRIMARY KEY,
    order_id    UUID          NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    sku         VARCHAR(64)   NOT NULL,
    quantity    INTEGER       NOT NULL CHECK (quantity > 0),
    unit_price  NUMERIC(14,2) NOT NULL CHECK (unit_price > 0)
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

-- Outbox Pattern: evento gravado na mesma transação do pedido.
CREATE TABLE outbox_events (
    id            UUID PRIMARY KEY,
    aggregate_id  UUID        NOT NULL,
    event_type    VARCHAR(60) NOT NULL,
    payload       TEXT        NOT NULL,
    status        VARCHAR(20) NOT NULL,
    attempts      INTEGER     NOT NULL DEFAULT 0,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at  TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_outbox_status_created ON outbox_events (status, created_at);

-- Idempotência do consumidor: cada evento é processado no máximo uma vez.
CREATE TABLE processed_events (
    event_id      UUID PRIMARY KEY,
    processed_at  TIMESTAMP WITH TIME ZONE NOT NULL
);
