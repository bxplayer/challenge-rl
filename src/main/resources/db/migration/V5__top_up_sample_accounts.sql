-- Saldos holgados para el emisor de los ejemplos del enunciado: la demo y los ejemplos se pueden repetir muchas
-- veces sin quedarse sin fondos. El caso de fondos insuficientes se muestra con 113412, que tiene 100 USD.
UPDATE accounts SET balance = 1000000, updated_at = now() WHERE user_id = '113411' AND currency = 'USD';
UPDATE accounts SET balance = 100000, updated_at = now() WHERE user_id = '113411' AND currency = 'EUR';
