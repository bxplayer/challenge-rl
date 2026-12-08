package com.challenge.payments.infrastructure.ledger;

import com.challenge.payments.domain.model.Account;
import com.challenge.payments.domain.port.AccountRepository;
import java.util.Currency;
import java.util.List;
import org.springframework.stereotype.Repository;

/** Adaptador de {@link AccountRepository}: lee las cuentas de un usuario de la tabla accounts. */
@Repository
class AccountPersistenceAdapter implements AccountRepository {

    private final AccountJpaRepository accounts;

    AccountPersistenceAdapter(AccountJpaRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public List<Account> findByUser(String userId) {
        return accounts.findByUser(userId).stream()
                .map(a -> new Account(a.getUserId(), Currency.getInstance(a.getCurrency()), a.getBalance(),
                        Account.Status.valueOf(a.getStatus()), a.isPrimary()))
                .toList();
    }
}
