package com.mofid.payment.notification;

import com.mofid.payment.domain.OperationType;

public record NotificationCommand(
        String transactionId,
        OperationType type,
        Role role,
        String accountId,
        long amount) {

    public enum Role {
        SENDER,
        RECEIVER
    }
}
