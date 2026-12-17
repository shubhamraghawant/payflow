package com.payflow.payment.kafka;

import com.payflow.common.enums.FraudDecision;
import com.payflow.common.enums.PaymentStatus;
import com.payflow.common.events.FraudDecisionEvent;
import com.payflow.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class FraudDecisionConsumerTest {

    @Mock
    private PaymentService paymentService;

    @InjectMocks
    private FraudDecisionConsumer consumer;

    @Test
    void shouldUpdatePaymentStatusWhenValidEventReceived() {
        UUID paymentId = UUID.randomUUID();
        FraudDecisionEvent event = new FraudDecisionEvent(
                paymentId.toString(), FraudDecision.APPROVED, "All checks passed", Instant.now());

        consumer.consume(event);

        verify(paymentService).updatePaymentStatus(paymentId, PaymentStatus.APPROVED);
    }

    @Test
    void shouldIgnoreInvalidPaymentUuidWithoutThrowing() {
        FraudDecisionEvent event = new FraudDecisionEvent(
                "not-a-valid-uuid", FraudDecision.FLAGGED, "Test", Instant.now());

        consumer.consume(event);

        verify(paymentService, never()).updatePaymentStatus(any(), any());
    }

    @Test
    void shouldIgnoreNullEventWithoutThrowing() {
        consumer.consume(null);

        verify(paymentService, never()).updatePaymentStatus(any(), any());
    }
}
