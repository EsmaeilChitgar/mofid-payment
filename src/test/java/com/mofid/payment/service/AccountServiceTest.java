package com.mofid.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mofid.payment.exception.AccountAlreadyExistsException;
import com.mofid.payment.exception.InvalidTransactionException;
import com.mofid.payment.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AccountServiceTest extends IntegrationTestSupport {

    @Autowired
    private AccountService accountService;

    @Autowired
    private BalanceService balanceService;

    @Test
    void anAccountIsCreatedWithItsInitialBalance() {
        accountService.createAccount("A", 1_000);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
    }

    @Test
    void aSecondAccountWithTheSameIdIsRejectedAndChangesNothing() {
        accountService.createAccount("A", 1_000);

        assertThatThrownBy(() -> accountService.createAccount("A", 10))
                .isInstanceOf(AccountAlreadyExistsException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
    }

    @Test
    void aNegativeInitialBalanceIsRejected() {
        assertThatThrownBy(() -> accountService.createAccount("A", -1))
                .isInstanceOf(InvalidTransactionException.class);
    }

    @Test
    void aBlankAccountIdIsRejected() {
        assertThatThrownBy(() -> accountService.createAccount(" ", 100))
                .isInstanceOf(InvalidTransactionException.class);
    }
}
