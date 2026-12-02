package com.mofid.payment.service;

import com.mofid.payment.domain.OperationType;
import com.mofid.payment.domain.ProcessedTransaction;
import com.mofid.payment.exception.AccountNotFoundException;
import com.mofid.payment.exception.IdempotencyConflictException;
import com.mofid.payment.exception.InsufficientFundsException;
import com.mofid.payment.exception.InvalidTransactionException;
import com.mofid.payment.notification.NotificationCommand;
import com.mofid.payment.notification.NotificationCommand.Role;
import com.mofid.payment.notification.NotificationCommandPublisher;
import com.mofid.payment.repository.AccountRepository;
import com.mofid.payment.repository.ProcessedTransactionRepository;
import java.time.Instant;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DefaultBalanceService implements BalanceService {

    private final AccountRepository accountRepository;
    private final ProcessedTransactionRepository processedTransactionRepository;
    private final NotificationCommandPublisher notificationCommandPublisher;

    @Override
    @Transactional
    public long credit(String accountId, long amount, String transactionId) {
        validate(transactionId, amount, accountId);

        if (!claim(transactionId, OperationType.CREDIT, accountId, null, amount)) {
            return replay(transactionId, OperationType.CREDIT, accountId, null, amount, accountId);
        }

        creditBalance(accountId, amount);

        long balance = balanceOf(accountId);
        notificationCommandPublisher.publish(
                new NotificationCommand(transactionId, OperationType.CREDIT, Role.RECEIVER, accountId, amount));
        return balance;
    }

    @Override
    @Transactional
    public long debit(String accountId, long amount, String transactionId) {
        validate(transactionId, amount, accountId);

        if (!claim(transactionId, OperationType.DEBIT, accountId, null, amount)) {
            return replay(transactionId, OperationType.DEBIT, accountId, null, amount, accountId);
        }

        debitBalance(accountId, amount);

        long balance = balanceOf(accountId);
        notificationCommandPublisher.publish(
                new NotificationCommand(transactionId, OperationType.DEBIT, Role.SENDER, accountId, amount));
        return balance;
    }

    @Override
    @Transactional
    public long transfer(String sourceAccountId, String destinationAccountId, long amount, String transactionId) {
        validate(transactionId, amount, sourceAccountId, destinationAccountId);
        if (sourceAccountId.equals(destinationAccountId)) {
            throw new InvalidTransactionException("a transfer between the same account is not supported");
        }

        if (!claim(transactionId, OperationType.TRANSFER, sourceAccountId, destinationAccountId, amount)) {
            return replay(transactionId, OperationType.TRANSFER, sourceAccountId, destinationAccountId, amount, sourceAccountId);
        }

        applyTransfer(sourceAccountId, destinationAccountId, amount);

        long balance = balanceOf(sourceAccountId);
        notificationCommandPublisher.publish(
                new NotificationCommand(transactionId, OperationType.TRANSFER, Role.SENDER, sourceAccountId, amount));
        notificationCommandPublisher.publish(
                new NotificationCommand(transactionId, OperationType.TRANSFER, Role.RECEIVER, destinationAccountId, amount));
        return balance;
    }

    @Override
    @Transactional(readOnly = true)
    public long getBalance(String accountId) {
        validateAccountId(accountId);
        return balanceOf(accountId);
    }

    private void applyTransfer(String sourceAccountId, String destinationAccountId, long amount) {
        if (sourceAccountId.compareTo(destinationAccountId) < 0) {
            debitBalance(sourceAccountId, amount);
            creditBalance(destinationAccountId, amount);
        } else {
            creditBalance(destinationAccountId, amount);
            debitBalance(sourceAccountId, amount);
        }
    }

    private void creditBalance(String accountId, long amount) {
        int updated = accountRepository.addToBalance(accountId, amount, Long.MAX_VALUE - amount);
        if (updated == 0) {
            requireAccount(accountId);
            throw new InvalidTransactionException(
                    "crediting " + amount + " overflows the balance of account '" + accountId + "'");
        }
    }

    private void debitBalance(String accountId, long amount) {
        int updated = accountRepository.subtractFromBalance(accountId, amount);
        if (updated == 0) {
            requireAccount(accountId);
            throw new InsufficientFundsException(accountId, amount);
        }
    }

    private boolean claim(
            String transactionId,
            OperationType type,
            String sourceAccountId,
            String destinationAccountId,
            long amount) {
        return processedTransactionRepository.claim(
                transactionId,
                type.name(),
                sourceAccountId,
                destinationAccountId,
                amount,
                Instant.now()) == 1;
    }

    private long replay(
            String transactionId,
            OperationType type,
            String sourceAccountId,
            String destinationAccountId,
            long amount,
            String accountId) {
        ProcessedTransaction processed = processedTransactionRepository.findById(transactionId)
                .orElseThrow(() -> new IdempotencyConflictException(transactionId));
        boolean sameOperation = processed.getType() == type
                && processed.getSourceAccountId().equals(sourceAccountId)
                && Objects.equals(processed.getDestinationAccountId(), destinationAccountId)
                && processed.getAmount() == amount;
        if (!sameOperation) {
            throw new IdempotencyConflictException(transactionId);
        }
        return balanceOf(accountId);
    }

    private long balanceOf(String accountId) {
        return accountRepository.findBalanceById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    private void requireAccount(String accountId) {
        if (!accountRepository.existsById(accountId)) {
            throw new AccountNotFoundException(accountId);
        }
    }

    private static void validate(String transactionId, long amount, String... accountIds) {
        if (transactionId == null || transactionId.isBlank()) {
            throw new InvalidTransactionException("transactionId must not be blank");
        }
        if (amount <= 0) {
            throw new InvalidTransactionException("amount must be positive but was " + amount);
        }
        for (String accountId : accountIds) {
            validateAccountId(accountId);
        }
    }

    private static void validateAccountId(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new InvalidTransactionException("accountId must not be blank");
        }
    }
}
