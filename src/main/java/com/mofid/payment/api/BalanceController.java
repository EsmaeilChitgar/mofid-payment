package com.mofid.payment.api;

import com.mofid.payment.dto.AccountTransactionRequest;
import com.mofid.payment.dto.BalanceResponse;
import com.mofid.payment.dto.TransferRequest;
import com.mofid.payment.service.BalanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/balances")
@RequiredArgsConstructor
public class BalanceController {

    private final BalanceService balanceService;

    @PostMapping("/credit")
    public BalanceResponse credit(@Valid @RequestBody AccountTransactionRequest request) {
        long balance = balanceService.credit(request.accountId(), request.amount(), request.transactionId());
        return new BalanceResponse(request.accountId(), balance);
    }

    @PostMapping("/debit")
    public BalanceResponse debit(@Valid @RequestBody AccountTransactionRequest request) {
        long balance = balanceService.debit(request.accountId(), request.amount(), request.transactionId());
        return new BalanceResponse(request.accountId(), balance);
    }

    @PostMapping("/transfer")
    public BalanceResponse transfer(@Valid @RequestBody TransferRequest request) {
        long balance = balanceService.transfer(
                request.sourceAccountId(),
                request.destinationAccountId(),
                request.amount(),
                request.transactionId());
        return new BalanceResponse(request.sourceAccountId(), balance);
    }
}
