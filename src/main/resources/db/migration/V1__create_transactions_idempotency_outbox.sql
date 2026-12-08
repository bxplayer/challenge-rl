-- Transacciones de pago: columnas comunes + datos propios de cada tipo en JSONB
CREATE TABLE transactions (
    id              VARCHAR(64)    PRIMARY KEY,
    type            VARCHAR(20)    NOT NULL CHECK (type IN ('CARD', 'BANK_TRANSFER', 'P2P')),
    user_id         VARCHAR(64)    NOT NULL,
    counterparty_id VARCHAR(64),
    amount          NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    currency        CHAR(3)        NOT NULL,
    status          VARCHAR(20)    NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED',
                                                              'COMPENSATING', 'REVERSED', 'COMPENSATION_FAILED')),
    details         JSONB          NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    updated_at      TIMESTAMPTZ    NOT NULL,
    version         BIGINT         NOT NULL DEFAULT 0
);

-- Historial de un usuario, más recientes primero
CREATE INDEX idx_transactions_user_created ON transactions (user_id, created_at DESC);

-- P2P en el historial del receptor (parcial: solo filas con contraparte)
CREATE INDEX idx_transactions_counterparty_created ON transactions (counterparty_id, created_at DESC)
    WHERE counterparty_id IS NOT NULL;

-- Idempotencia: la clave primaria impide dos pagos con la misma key del mismo usuario
CREATE TABLE idempotency_keys (
    user_id         VARCHAR(64)  NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash    CHAR(64)     NOT NULL, -- SHA-256 del body normalizado: misma key con otro body → 422
    transaction_id  VARCHAR(64)  NOT NULL REFERENCES transactions (id),
    created_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, idempotency_key)
);

-- Outbox: eventos guardados en la misma transacción que el pago, publicados después por el relay
CREATE TABLE outbox (
    id           UUID        PRIMARY KEY,           -- id del evento (lo usa la inbox para detectar duplicados)
    aggregate_id VARCHAR(64) NOT NULL,              -- id de la transacción, key del mensaje en Kafka
    event_type   VARCHAR(50) NOT NULL,
    payload      JSONB       NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    sent_at      TIMESTAMPTZ                        -- NULL mientras está pendiente
);

-- Solo los pendientes: el índice se mantiene chico aunque haya millones de eventos enviados
CREATE INDEX idx_outbox_pending ON outbox (created_at) WHERE sent_at IS NULL;
