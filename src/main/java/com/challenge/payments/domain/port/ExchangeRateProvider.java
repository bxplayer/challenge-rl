package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.ExchangeRate;
import java.util.Currency;
import java.util.Optional;

/**
 * Puerto de salida: de dónde salen las cotizaciones. Solo se piden tasas contra USD (la moneda pivote);
 * las inversas y cruzadas las calcula la aplicación. Hoy lo implementa una tabla con caché; en producción
 * podría implementarlo el cliente de un proveedor de cotizaciones.
 */
public interface ExchangeRateProvider {

    /** La tasa USD → currency con su fecha de publicación; vacío si no hay cotización para esa moneda. */
    Optional<ExchangeRate> usdRate(Currency currency);
}
