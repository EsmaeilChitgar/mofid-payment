package com.mofid.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record AccountTransactionRequest(
        @NotBlank String accountId,
        @Positive long amount,
        @NotBlank String transactionId) {
}
