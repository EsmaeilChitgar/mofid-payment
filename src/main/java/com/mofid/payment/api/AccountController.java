package com.mofid.payment.api;

import com.mofid.payment.dto.BalanceResponse;
import com.mofid.payment.dto.CreateAccountRequest;
import com.mofid.payment.domain.Account;
import com.mofid.payment.service.AccountService;
import com.mofid.payment.service.BalanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final BalanceService balanceService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BalanceResponse create(@Valid @RequestBody CreateAccountRequest request) {
        Account account = accountService.createAccount(request.accountId(), request.initialBalance());
        return new BalanceResponse(account.getId(), account.getBalance());
    }

    @GetMapping("/{accountId}/balance")
    public BalanceResponse balance(@PathVariable String accountId) {
        return new BalanceResponse(accountId, balanceService.getBalance(accountId));
    }
}
