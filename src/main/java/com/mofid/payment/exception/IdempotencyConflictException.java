package com.mofid.payment.exception;

public class IdempotencyConflictException extends BalanceException {

    public IdempotencyConflictException(String transactionId) {
        super("transaction id '" + transactionId + "' was already used for a different operation");
    }
}
