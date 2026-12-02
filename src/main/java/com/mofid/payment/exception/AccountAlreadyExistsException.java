package com.mofid.payment.exception;

public class AccountAlreadyExistsException extends BalanceException {

    public AccountAlreadyExistsException(String accountId) {
        super("account '" + accountId + "' already exists");
    }
}
