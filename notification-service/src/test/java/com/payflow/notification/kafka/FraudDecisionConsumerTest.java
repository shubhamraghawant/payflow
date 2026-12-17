package com.payflow.notification.kafka;

import com.payflow.common.enums.FraudDecision;
import com.payflow.common.events.FraudDecisionEvent;
import com.payflow.notification.entity.Notification;
import com.payflow.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FraudDecisionConsumerTest {

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private FraudDecisionConsumer consumer;

    @Test
    void shouldPersistCriticalNotificationForFlaggedPayment() {
        FraudDecisionEvent event = new FraudDecisionEvent("pay-1", FraudDecision.FLAGGED, "Amount exceeds threshold", Instant.now());
        when(notificationRepository.existsByPaymentIdAndSeverity("pay-1", Notification.Severity.CRITICAL))
                .thenReturn(false);

        consumer.consume(event);

        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void shouldSkipDuplicateNotificationOnEventReplay() {
        FraudDecisionEvent event = new FraudDecisionEvent("pay-1", FraudDecision.FLAGGED, "Amount exceeds threshold", Instant.now());
        when(notificationRepository.existsByPaymentIdAndSeverity("pay-1", Notification.Severity.CRITICAL))
                .thenReturn(true);

        consumer.consume(event);

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void shouldIgnoreMalformedEventWithoutThrowing() {
        consumer.consume(null);
        consumer.consume(new FraudDecisionEvent(null, FraudDecision.APPROVED, "Missing id", Instant.now()));

        verify(notificationRepository, never()).save(any());
    }
}
