package com.challenge.payments.domain.port;

import com.challenge.payments.domain.model.Account;
import java.util.List;

/** Puerto de salida: las cuentas (una por moneda) de cada usuario. */
public interface AccountRepository {

    /** Las cuentas del usuario; vacía si no tiene ninguna. */
    List<Account> findByUser(String userId);
}
