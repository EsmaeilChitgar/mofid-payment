package com.mofid.payment.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationCommandPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public void publish(NotificationCommand command) {
        eventPublisher.publishEvent(command);
    }
}
