package com.mofid.payment.exception;

public class InsufficientFundsException extends BalanceException {

    public InsufficientFundsException(String accountId, long amount) {
        super("account '" + accountId + "' cannot be debited with " + amount);
    }
}
