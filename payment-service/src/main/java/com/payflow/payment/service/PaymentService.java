package com.payflow.payment.service;

import com.payflow.common.enums.PaymentStatus;
import com.payflow.common.events.PaymentEvent;
import com.payflow.payment.dto.CreatePaymentRequest;
import com.payflow.payment.dto.PaymentResponse;
import com.payflow.payment.entity.Payment;
import com.payflow.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Core business logic for payment creation, retrieval, and status management.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private static final String PAYMENT_INITIATED_TOPIC = "payment.initiated";

    private final PaymentRepository paymentRepository;
    private final KafkaTemplate<String, PaymentEvent> kafkaTemplate;

    /**
     * Creates a new payment, persists it (committing before Kafka publish to avoid
     * downstream consumer race conditions and holding DB connections across I/O),
     * and publishes a PaymentEvent to Kafka.
     *
     * @param request the payment creation request
     * @return the created payment as a response DTO
     */
    public PaymentResponse createPayment(CreatePaymentRequest request) {
        Payment payment = Payment.builder()
                .amount(request.amount())
                .currency(request.currency().toUpperCase(Locale.ROOT))
                .senderId(request.senderId())
                .receiverId(request.receiverId())
                .status(PaymentStatus.PENDING)
                .build();

        Payment saved = paymentRepository.save(payment);
        String paymentIdStr = saved.getId().toString();
        log.info("Payment created with id={}, amount={} {}", saved.getId(), saved.getAmount(), saved.getCurrency());

        PaymentEvent event = new PaymentEvent(
                paymentIdStr,
                saved.getAmount(),
                saved.getCurrency(),
                saved.getSenderId(),
                saved.getReceiverId(),
                Instant.now()
        );

        CompletableFuture<SendResult<String, PaymentEvent>> future =
                kafkaTemplate.send(PAYMENT_INITIATED_TOPIC, paymentIdStr, event);
        if (future != null) {
            future.whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish PaymentEvent to topic={} for paymentId={}: {}",
                            PAYMENT_INITIATED_TOPIC, paymentIdStr, ex.getMessage(), ex);
                } else {
                    log.info("PaymentEvent published to topic={} for paymentId={}",
                            PAYMENT_INITIATED_TOPIC, paymentIdStr);
                }
            });
        }

        return toResponse(saved);
    }

    /**
     * Retrieves a payment by its ID.
     *
     * @param id the payment UUID
     * @return the payment response
     * @throws jakarta.persistence.EntityNotFoundException if not found
     */
    @Transactional(readOnly = true)
    public PaymentResponse getPayment(UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Payment not found: " + id));
        return toResponse(payment);
    }

    /**
     * Returns a paginated list of all payments.
     *
     * @param pageable pagination parameters
     * @return page of payment responses
     */
    @Transactional(readOnly = true)
    public Page<PaymentResponse> getAllPayments(Pageable pageable) {
        return paymentRepository.findAll(pageable).map(this::toResponse);
    }

    /**
     * Updates the status of a payment. Called internally by the fraud decision consumer.
     * Skips redundant DB writes if the payment is already in the target status.
     *
     * @param id     the payment UUID
     * @param status the new status to set
     */
    @Transactional
    public void updatePaymentStatus(UUID id, PaymentStatus status) {
        paymentRepository.findById(id).ifPresentOrElse(payment -> {
            if (payment.getStatus() == status) {
                log.debug("Payment id={} already in status {}, skipping redundant update", id, status);
                return;
            }
            payment.setStatus(status);
            paymentRepository.save(payment);
            log.info("Payment id={} status updated to {}", id, status);
        }, () -> log.warn("Payment id={} not found for status update to {}", id, status));
    }

    private PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getSenderId(),
                payment.getReceiverId(),
                payment.getStatus(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}
