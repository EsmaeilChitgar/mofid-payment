package com.mofid.payment.service;

public interface BalanceService {

    long credit(String accountId, long amount, String transactionId);

    long debit(String accountId, long amount, String transactionId);

    long transfer(String sourceAccountId, String destinationAccountId, long amount, String transactionId);

    long getBalance(String accountId);
}
