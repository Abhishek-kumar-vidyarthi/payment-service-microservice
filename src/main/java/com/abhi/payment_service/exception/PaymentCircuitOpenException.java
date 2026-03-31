package com.abhi.payment_service.exception;

/**
 * Custom Exception: Thrown when the Circuit Breaker is in the "OPEN" state.
 * This skips retrying entirely and fast-fails because the payment gateway is confirmed DOWN.
 */
public class PaymentCircuitOpenException extends RuntimeException {
    
    public PaymentCircuitOpenException(String message) {
        super(message);
    }
}
