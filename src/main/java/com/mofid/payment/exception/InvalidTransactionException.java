package com.mofid.payment.exception;

public class InvalidTransactionException extends BalanceException {

    public InvalidTransactionException(String message) {
        super(message);
    }
}
