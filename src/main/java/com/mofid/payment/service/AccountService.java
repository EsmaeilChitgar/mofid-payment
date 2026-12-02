package com.mofid.payment.service;

import com.mofid.payment.domain.Account;
import com.mofid.payment.exception.AccountAlreadyExistsException;
import com.mofid.payment.exception.InvalidTransactionException;
import com.mofid.payment.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;

    @Transactional
    public Account createAccount(String accountId, long initialBalance) {
        if (accountId == null || accountId.isBlank()) {
            throw new InvalidTransactionException("accountId must not be blank");
        }
        if (initialBalance < 0) {
            throw new InvalidTransactionException("initialBalance must not be negative but was " + initialBalance);
        }
        try {
            return accountRepository.saveAndFlush(new Account(accountId, initialBalance));
        } catch (DataIntegrityViolationException e) {
            throw new AccountAlreadyExistsException(accountId);
        }
    }
}
