-- Cotización congelada al crear el pago: solo cuando se cobra desde una cuenta en otra moneda.
-- amount/currency siguen siendo lo que pidió el cliente; fx_charged_* es lo que sale de su cuenta.
ALTER TABLE transactions
    ADD COLUMN fx_charged_amount    NUMERIC(19, 4),
    ADD COLUMN fx_charged_currency  CHAR(3),
    ADD COLUMN fx_rate              NUMERIC(24, 12),  -- tasa aplicada: charged = amount × rate
    ADD COLUMN fx_rate_published_at TIMESTAMPTZ;

-- Las cuatro columnas van juntas: o hay conversión completa o no hay ninguna
ALTER TABLE transactions ADD CONSTRAINT transactions_fx_all_or_nothing CHECK (
    (fx_charged_amount IS NULL AND fx_charged_currency IS NULL AND fx_rate IS NULL AND fx_rate_published_at IS NULL)
    OR (fx_charged_amount > 0 AND fx_charged_currency IS NOT NULL AND fx_rate > 0
        AND fx_rate_published_at IS NOT NULL AND fx_charged_currency <> currency));
