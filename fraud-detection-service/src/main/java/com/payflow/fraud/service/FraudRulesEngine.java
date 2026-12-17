package com.payflow.fraud.service;

import com.payflow.common.enums.FraudDecision;
import com.payflow.common.events.FraudDecisionEvent;
import com.payflow.common.events.PaymentEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fraud rules evaluation engine.
 *
 * <p>Rules applied in order:
 * <ol>
 *   <li>RULE 1: Amount exceeds $10,000 threshold → FLAGGED</li>
 *   <li>RULE 2: Unsupported currency → FLAGGED</li>
 *   <li>RULE 3: Same sender submits more than 3 payments within 60 seconds → FLAGGED (rate limit)</li>
 * </ol>
 *
 * <p>If all rules pass → APPROVED
 */
@Service
@Slf4j
public class FraudRulesEngine {

    private static final BigDecimal AMOUNT_THRESHOLD = new BigDecimal("10000");
    private static final long RATE_LIMIT_WINDOW_SECONDS = 60L;
    private static final int RATE_LIMIT_MAX_PAYMENTS = 3;

    private static final Set<String> SUPPORTED_CURRENCIES = Set.of(
            "USD", "EUR", "INR", "GBP", "AUD", "CAD"
    );

    /**
     * ConcurrentHashMap tracking payment timestamps per senderId for rate-limiting.
     * Deques store Instant timestamps of recent payments.
     */
    private final ConcurrentHashMap<String, Deque<Instant>> senderPaymentTimestamps = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired
    public FraudRulesEngine() {
        this(Clock.systemUTC());
    }

    FraudRulesEngine(Clock clock) {
        this.clock = clock;
    }

    /**
     * Evaluates a payment event against all fraud rules.
     *
     * @param event the payment event to evaluate
     * @return a FraudDecisionEvent with the verdict and reason
     */
    public FraudDecisionEvent evaluate(PaymentEvent event) {
        log.info("Evaluating payment: id={}, amount={} {}, sender={}",
                event.paymentId(), event.amount(), event.currency(), event.senderId());

        // RULE 1: Amount threshold check
        if (event.amount() != null && event.amount().compareTo(AMOUNT_THRESHOLD) > 0) {
            log.warn("RULE 1 triggered: paymentId={}, amount={}", event.paymentId(), event.amount());
            return buildDecision(event.paymentId(), FraudDecision.FLAGGED, "Amount exceeds threshold");
        }

        // RULE 2: Currency support check
        String normalizedCurrency = event.currency() != null ? event.currency().toUpperCase(Locale.ROOT) : "";
        if (!SUPPORTED_CURRENCIES.contains(normalizedCurrency)) {
            log.warn("RULE 2 triggered: paymentId={}, currency={}", event.paymentId(), event.currency());
            return buildDecision(event.paymentId(), FraudDecision.FLAGGED, "Unsupported currency");
        }

        // RULE 3: Rate limit check per sender
        if (event.senderId() != null && isRateLimitExceeded(event.senderId())) {
            log.warn("RULE 3 triggered: paymentId={}, sender={}", event.paymentId(), event.senderId());
            return buildDecision(event.paymentId(), FraudDecision.FLAGGED, "Rate limit exceeded");
        }

        log.info("Payment APPROVED: paymentId={}", event.paymentId());
        return buildDecision(event.paymentId(), FraudDecision.APPROVED, "All checks passed");
    }

    /**
     * Checks if a sender has exceeded the rate limit (more than 3 payments in 60 seconds).
     * Evicts expired timestamps atomically inside ConcurrentHashMap#compute.
     *
     * @param senderId the sender's unique identifier
     * @return true if the rate limit is exceeded
     */
    private boolean isRateLimitExceeded(String senderId) {
        Instant now = clock.instant();
        Instant windowStart = now.minusSeconds(RATE_LIMIT_WINDOW_SECONDS);

        boolean[] exceeded = {false};
        senderPaymentTimestamps.compute(senderId, (k, timestamps) -> {
            if (timestamps == null) {
                timestamps = new ArrayDeque<>(RATE_LIMIT_MAX_PAYMENTS + 1);
            }
            evictExpired(timestamps, windowStart);

            if (timestamps.size() >= RATE_LIMIT_MAX_PAYMENTS) {
                exceeded[0] = true;
                return timestamps;
            }

            timestamps.addLast(now);
            return timestamps;
        });
        return exceeded[0];
    }

    /**
     * Periodically purges inactive sender entries whose sliding windows have fully expired
     * to prevent unbounded heap growth over time.
     */
    @Scheduled(fixedDelay = 60_000)
    public void evictStaleSenders() {
        Instant windowStart = clock.instant().minusSeconds(RATE_LIMIT_WINDOW_SECONDS);
        for (String senderId : senderPaymentTimestamps.keySet()) {
            senderPaymentTimestamps.computeIfPresent(senderId, (k, timestamps) -> {
                evictExpired(timestamps, windowStart);
                return timestamps.isEmpty() ? null : timestamps;
            });
        }
    }

    int getTrackedSenderCount() {
        return senderPaymentTimestamps.size();
    }

    private void evictExpired(Deque<Instant> timestamps, Instant windowStart) {
        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(windowStart)) {
            timestamps.pollFirst();
        }
    }

    private FraudDecisionEvent buildDecision(String paymentId, FraudDecision decision, String reason) {
        return new FraudDecisionEvent(paymentId, decision, reason, clock.instant());
    }
}
