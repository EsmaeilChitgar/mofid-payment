package com.mofid.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

public record CreateAccountRequest(
        @NotBlank String accountId,
        @PositiveOrZero long initialBalance) {
}
