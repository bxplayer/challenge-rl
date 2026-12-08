-- Progreso y auditoría de la saga: un registro por paso ejecutado contra un sistema externo.
-- Si la app se cae entre dos pasos, al reprocesar se saltean los ya hechos y se usa su referencia externa
-- (por ejemplo, se captura con la autorización ya obtenida en vez de autorizar dos veces).
-- Por eso un evento repetido de Kafka no necesita una inbox: la clave primaria impide repetir un paso.
CREATE TABLE transaction_steps (
    transaction_id     VARCHAR(64)  NOT NULL REFERENCES transactions (id),
    step               VARCHAR(30)  NOT NULL,  -- authorize, capture, void, debit, credit, send, refund
    outcome            VARCHAR(20)  NOT NULL CHECK (outcome IN ('APPROVED', 'DECLINED')),
    external_reference VARCHAR(100),           -- id que devolvió el sistema externo (si aprobó)
    detail             VARCHAR(255),           -- motivo del rechazo (si rechazó)
    created_at         TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (transaction_id, step),
    CHECK (outcome <> 'APPROVED' OR external_reference IS NOT NULL)
);
