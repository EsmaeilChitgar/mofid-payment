package com.mofid.payment.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.mofid.payment.domain.OperationType;
import com.mofid.payment.notification.NotificationCommand.Role;
import com.mofid.payment.service.BalanceService;
import com.mofid.payment.support.IntegrationTestSupport;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class NotificationTest extends IntegrationTestSupport {

    @Autowired
    private BalanceService balanceService;

    @MockitoSpyBean
    private NotificationCommandPublisher notificationCommandPublisher;

    @MockitoSpyBean
    private LoggingNotificationCommandHandler notificationCommandHandler;

    @Test
    void aCreditNotifiesTheReceiver() {
        givenAccount("A", 1_000);

        balanceService.credit("A", 500, "TX-1");

        assertThat(publishedCommands()).containsExactly(
                new NotificationCommand("TX-1", OperationType.CREDIT, Role.RECEIVER, "A", 500));
    }

    @Test
    void theCommandIsHandledAfterTheTransactionCommitted() {
        givenAccount("A", 1_000);

        balanceService.credit("A", 500, "TX-1");

        Mockito.verify(notificationCommandHandler).handle(
                new NotificationCommand("TX-1", OperationType.CREDIT, Role.RECEIVER, "A", 500));
    }

    @Test
    void aDebitNotifiesTheSender() {
        givenAccount("A", 1_000);

        balanceService.debit("A", 500, "TX-1");

        assertThat(publishedCommands()).containsExactly(
                new NotificationCommand("TX-1", OperationType.DEBIT, Role.SENDER, "A", 500));
    }

    @Test
    void aTransferNotifiesBothTheSenderAndTheReceiver() {
        givenAccount("A", 1_000);
        givenAccount("B", 500);

        balanceService.transfer("A", "B", 300, "TX-1");

        assertThat(publishedCommands()).containsExactly(
                new NotificationCommand("TX-1", OperationType.TRANSFER, Role.SENDER, "A", 300),
                new NotificationCommand("TX-1", OperationType.TRANSFER, Role.RECEIVER, "B", 300));
    }

    @Test
    void aRepeatedOperationNotifiesNobodyAgain() {
        givenAccount("A", 1_000);

        balanceService.credit("A", 500, "TX-1");
        Mockito.clearInvocations(notificationCommandPublisher);
        balanceService.credit("A", 500, "TX-1");

        assertThat(publishedCommands()).isEmpty();
    }

    private List<NotificationCommand> publishedCommands() {
        return Mockito.mockingDetails(notificationCommandPublisher).getInvocations().stream()
                .map(invocation -> (NotificationCommand) invocation.getArgument(0))
                .collect(Collectors.toList());
    }
}
