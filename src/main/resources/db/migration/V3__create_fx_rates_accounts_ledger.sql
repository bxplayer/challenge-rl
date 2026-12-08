-- Tasas de cambio: solo contra USD (moneda pivote). Las cruzadas se calculan (EUR->ARS = EUR->USD->ARS),
-- así con N monedas alcanzan N filas en lugar de N².
CREATE TABLE fx_rates (
    currency     CHAR(3)        PRIMARY KEY CHECK (currency <> 'USD'),
    rate_per_usd NUMERIC(24, 12) NOT NULL CHECK (rate_per_usd > 0),  -- cuántas unidades de currency vale 1 USD
    published_at TIMESTAMPTZ    NOT NULL                             -- se guarda en el pago para auditar con qué tasa se cobró
);

-- Cuentas: una por usuario y moneda. El saldo nunca puede ser negativo, aunque el código tuviera un bug.
CREATE TABLE accounts (
    user_id    VARCHAR(64)    NOT NULL,
    currency   CHAR(3)        NOT NULL,
    balance    NUMERIC(19, 4) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    status     VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED')),
    -- La cuenta desde la que se convierte cuando el usuario paga en una moneda que no tiene
    is_primary BOOLEAN        NOT NULL DEFAULT FALSE,
    version    BIGINT         NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, currency)
);

-- Una sola cuenta principal por usuario
CREATE UNIQUE INDEX uq_accounts_one_primary ON accounts (user_id) WHERE is_primary;

-- Libro de movimientos. La referencia de la operación (transacción:paso) es la clave primaria: un reintento no
-- puede debitar dos veces. Se anotan también los rechazos, así el reintento recibe la misma respuesta.
-- Los movimientos nunca se borran: una devolución es un movimiento nuevo que apunta al débito que devuelve.
CREATE TABLE ledger_entries (
    reference         VARCHAR(100)   PRIMARY KEY,
    user_id           VARCHAR(64)    NOT NULL,
    currency          CHAR(3)        NOT NULL,
    entry_type        VARCHAR(10)    NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT', 'REFUND')),
    amount            NUMERIC(19, 4) NOT NULL CHECK (amount > 0),
    outcome           VARCHAR(10)    NOT NULL CHECK (outcome IN ('APPROVED', 'DECLINED')),
    detail            VARCHAR(255),  -- motivo del rechazo
    refunds_reference VARCHAR(100),  -- en una devolución, el débito que devuelve
    created_at        TIMESTAMPTZ    NOT NULL,
    CHECK (outcome = 'APPROVED' OR detail IS NOT NULL),
    CHECK (entry_type <> 'REFUND' OR refunds_reference IS NOT NULL)
);

CREATE INDEX idx_ledger_entries_account ON ledger_entries (user_id, currency, created_at);

-- ---------- Datos de ejemplo (usuarios del enunciado) ----------

INSERT INTO fx_rates (currency, rate_per_usd, published_at) VALUES
    ('EUR', 0.920000000000, now()),
    ('GBP', 0.790000000000, now()),
    ('BRL', 5.650000000000, now()),
    ('ARS', 970.500000000000, now()),
    ('JPY', 151.200000000000, now());

INSERT INTO accounts (user_id, currency, balance, status, is_primary) VALUES
    ('113411', 'USD', 5000.0000, 'ACTIVE',  TRUE),   -- emisor de los ejemplos
    ('113411', 'EUR', 1000.0000, 'ACTIVE',  FALSE),
    ('113412', 'USD',  100.0000, 'ACTIVE',  TRUE),   -- receptor del P2P del ejemplo
    ('999999', 'USD',    0.0000, 'BLOCKED', TRUE);   -- cuenta bloqueada: un crédito se rechaza (demo de compensación)
