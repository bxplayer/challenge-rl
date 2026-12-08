-- Las cuentas de los usuarios son solo en pesos (ARS) y dólares (USD). Un pago en otra moneda (EUR, GBP...) se
-- sigue aceptando: se cobra convirtiendo desde la cuenta principal con la tasa congelada al crear el pago, y el
-- receptor de un P2P lo recibe convertido a su cuenta principal.

-- Datos de ejemplo: se quitan las cuentas en otras monedas (la EUR de 113411 y las que abrieron las demos).
-- Los movimientos de ledger_entries quedan como historial.
DELETE FROM accounts WHERE currency NOT IN ('ARS', 'USD');

-- A partir de acá la base no acepta una cuenta en otra moneda, aunque el código lo intente
ALTER TABLE accounts ADD CONSTRAINT accounts_currency_ars_usd CHECK (currency IN ('ARS', 'USD'));

-- 113411 (emisor de los ejemplos): USD sigue siendo la principal; se suma una cuenta en pesos
INSERT INTO accounts (user_id, currency, balance, status, is_primary)
VALUES ('113411', 'ARS', 500000000.0000, 'ACTIVE', FALSE)
ON CONFLICT (user_id, currency) DO NOTHING;

-- 113412 (receptor de los ejemplos): su cuenta principal pasa a ser en pesos. Primero se saca la marca de la USD,
-- porque el índice único parcial permite una sola cuenta principal por usuario.
UPDATE accounts SET is_primary = FALSE, updated_at = now() WHERE user_id = '113412' AND currency = 'USD';
INSERT INTO accounts (user_id, currency, balance, status, is_primary)
VALUES ('113412', 'ARS', 500000.0000, 'ACTIVE', TRUE)
ON CONFLICT (user_id, currency) DO UPDATE SET is_primary = TRUE, updated_at = now();
