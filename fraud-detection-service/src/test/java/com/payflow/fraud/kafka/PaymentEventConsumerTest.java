package com.payflow.fraud.kafka;

import com.payflow.common.enums.FraudDecision;
import com.payflow.common.events.FraudDecisionEvent;
import com.payflow.common.events.PaymentEvent;
import com.payflow.fraud.service.FraudRulesEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventConsumerTest {

    @Mock
    private KafkaTemplate<String, FraudDecisionEvent> kafkaTemplate;

    @Test
    void shouldEvaluateAndPublishDecision() {
        FraudRulesEngine engine = new FraudRulesEngine();
        PaymentEventConsumer consumer = new PaymentEventConsumer(engine, kafkaTemplate);
        PaymentEvent event = new PaymentEvent("pay-42", new BigDecimal("250.00"), "USD", "sender-1", "receiver-1", Instant.now());

        when(kafkaTemplate.send(eq("fraud.decision"), eq("pay-42"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(CompletableFuture.completedFuture(null));

        consumer.consume(event);

        ArgumentCaptor<FraudDecisionEvent> captor = ArgumentCaptor.forClass(FraudDecisionEvent.class);
        verify(kafkaTemplate).send(eq("fraud.decision"), eq("pay-42"), captor.capture());
        assertThat(captor.getValue().decision()).isEqualTo(FraudDecision.APPROVED);
        assertThat(captor.getValue().paymentId()).isEqualTo("pay-42");
    }

    @Test
    void shouldIgnoreNullPaymentEvent() {
        FraudRulesEngine engine = new FraudRulesEngine();
        PaymentEventConsumer consumer = new PaymentEventConsumer(engine, kafkaTemplate);

        consumer.consume(null);

        org.mockito.Mockito.verifyNoInteractions(kafkaTemplate);
    }
}
