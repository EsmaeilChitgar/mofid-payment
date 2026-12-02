package com.mofid.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mofid.payment.exception.AccountNotFoundException;
import com.mofid.payment.exception.InsufficientFundsException;
import com.mofid.payment.exception.InvalidTransactionException;
import com.mofid.payment.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BalanceServiceTest extends IntegrationTestSupport {

    @Autowired
    private BalanceService balanceService;

    @Test
    void creditIncreasesTheBalance() {
        givenAccount("A", 1_000);

        long balance = balanceService.credit("A", 500, "TX-1");

        assertThat(balance).isEqualTo(1_500);
        assertThat(balanceService.getBalance("A")).isEqualTo(1_500);
    }

    @Test
    void debitReducesTheBalance() {
        givenAccount("A", 1_000);

        long balance = balanceService.debit("A", 300, "TX-1");

        assertThat(balance).isEqualTo(700);
        assertThat(balanceService.getBalance("A")).isEqualTo(700);
    }

    @Test
    void transferReturnsTheBalanceOfTheSourceAccount() {
        givenAccount("A", 1_000);
        givenAccount("B", 500);

        long balance = balanceService.transfer("A", "B", 300, "TX-1");

        assertThat(balance).isEqualTo(700);
        assertThat(balanceService.getBalance("B")).isEqualTo(800);
    }

    @Test
    void aRepeatedOperationReturnsTheSameBalanceWithoutMovingMoneyAgain() {
        givenAccount("A", 1_000);

        long first = balanceService.debit("A", 300, "TX-1");
        long second = balanceService.debit("A", 300, "TX-1");

        assertThat(first).isEqualTo(700);
        assertThat(second).isEqualTo(700);
        assertThat(balanceService.getBalance("A")).isEqualTo(700);
    }

    @Test
    void debitOfTheWholeBalanceIsAllowed() {
        givenAccount("A", 1_000);

        balanceService.debit("A", 1_000, "TX-1");

        assertThat(balanceService.getBalance("A")).isZero();
    }

    @Test
    void debitBeyondTheBalanceIsRejectedAndChangesNothing() {
        givenAccount("A", 1_000);

        assertThatThrownBy(() -> balanceService.debit("A", 1_001, "TX-1"))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
    }

    @Test
    void transferMovesTheMoneyToTheDestinationAccount() {
        givenAccount("A", 1_000);
        givenAccount("B", 500);

        balanceService.transfer("A", "B", 300, "TX-1");

        assertThat(balanceService.getBalance("A")).isEqualTo(700);
        assertThat(balanceService.getBalance("B")).isEqualTo(800);
    }

    @Test
    void transferWithInsufficientFundsChangesNeitherAccount() {
        givenAccount("A", 1_000);
        givenAccount("B", 500);

        assertThatThrownBy(() -> balanceService.transfer("A", "B", 1_200, "TX-1"))
                .isInstanceOf(InsufficientFundsException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
        assertThat(balanceService.getBalance("B")).isEqualTo(500);
    }

    @Test
    void transferToTheSameAccountIsRejected() {
        givenAccount("A", 1_000);

        assertThatThrownBy(() -> balanceService.transfer("A", "A", 100, "TX-1"))
                .isInstanceOf(InvalidTransactionException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
    }

    @Test
    void nonPositiveAmountsAreRejected() {
        givenAccount("A", 1_000);

        assertThatThrownBy(() -> balanceService.credit("A", 0, "TX-1"))
                .isInstanceOf(InvalidTransactionException.class);
        assertThatThrownBy(() -> balanceService.credit("A", -1, "TX-1"))
                .isInstanceOf(InvalidTransactionException.class);
        assertThatThrownBy(() -> balanceService.debit("A", 0, "TX-1"))
                .isInstanceOf(InvalidTransactionException.class);
        assertThatThrownBy(() -> balanceService.transfer("A", "B", -1, "TX-1"))
                .isInstanceOf(InvalidTransactionException.class);

        assertThat(balanceService.getBalance("A")).isEqualTo(1_000);
    }

    @Test
    void aBlankTransactionIdIsRejected() {
        givenAccount("A", 1_000);

        assertThatThrownBy(() -> balanceService.credit("A", 100, " "))
                .isInstanceOf(InvalidTransactionException.class);
    }

    @Test
    void unknownAccountsAreRejected() {
        givenAccount("B", 500);

        assertThatThrownBy(() -> balanceService.credit("missing", 100, "TX-1"))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> balanceService.debit("missing", 100, "TX-1"))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> balanceService.transfer("missing", "B", 100, "TX-1"))
                .isInstanceOf(AccountNotFoundException.class);
        assertThatThrownBy(() -> balanceService.getBalance("missing"))
                .isInstanceOf(AccountNotFoundException.class);
    }
}
