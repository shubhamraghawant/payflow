package com.payflow.fraud;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.KafkaAdmin;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class FraudDetectionContextTest {

    @MockBean
    private KafkaAdmin kafkaAdmin;

    @Autowired
    @Qualifier("paymentEventKafkaListenerContainerFactory")
    private ConcurrentKafkaListenerContainerFactory<?, ?> listenerContainerFactory;

    @Test
    void contextLoadsWithPaymentEventContainerFactory() {
        assertThat(listenerContainerFactory).isNotNull();
    }
}
