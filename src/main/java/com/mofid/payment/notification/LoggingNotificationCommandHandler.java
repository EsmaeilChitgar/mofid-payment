package com.mofid.payment.notification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Slf4j
public class LoggingNotificationCommandHandler implements NotificationCommandHandler {

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(NotificationCommand command) {
        log.info(
                "notification: account {} is the {} of transaction {} ({} {}, amount {})",
                command.accountId(),
                command.role(),
                command.transactionId(),
                command.type(),
                command.role(),
                command.amount());
    }
}
