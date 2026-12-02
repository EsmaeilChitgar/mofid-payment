package com.mofid.payment.exception;

public class AccountNotFoundException extends BalanceException {

    public AccountNotFoundException(String accountId) {
        super("account '" + accountId + "' does not exist");
    }
}
