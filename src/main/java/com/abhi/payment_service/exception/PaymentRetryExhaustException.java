package com.abhi.payment_service.exception;

/**
 * Custom Exception: We throw this when all our 3 retry attempts have failed completely.
 * Our GlobalExceptionHandler listens for this specific error and sends a 503 "Service Unavailable"
 * message to the React frontend.
 */
public class PaymentRetryExhaustException extends RuntimeException{

    // Constructor used when we want to pass the original underlying error (like a TimeoutException)
    public PaymentRetryExhaustException(String message, Throwable cause) {
        super(message, cause); 
    }

    // Constructor used for a simple text message
    public PaymentRetryExhaustException(String message) {
        super(message);
    }
}
