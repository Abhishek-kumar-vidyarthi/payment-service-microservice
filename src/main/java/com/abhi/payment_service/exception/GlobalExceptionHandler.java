package com.abhi.payment_service.exception;

import com.razorpay.RazorpayException;
import com.stripe.exception.StripeException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.abhi.payment_service.dto.ApiErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    // 1. Handle Stripe API Errors
    @ExceptionHandler(StripeException.class)
    public ResponseEntity<ApiErrorResponse> handleStripeException(StripeException ex) {

        log.error("Stripe Gateway Error: {}", ex.getMessage());

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.BAD_GATEWAY.value(),
                "Payment Gateway Error",
                "There was an issue communicating with the payment provider. Please try again."
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_GATEWAY);
    }
    // 2. Handle missing or wrong JSON data (Validation Errors)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValidException(MethodArgumentNotValidException ex) {
        log.warn("Invalid Input Data Received: {}", ex.getMessage());

        // Extract the exact field that was wrong
        String errorMessage = ex.getBindingResult().getFieldError().getDefaultMessage();

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.BAD_REQUEST.value(),
                "Invalid Request",
                errorMessage
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }

    // ✅ NEW: Handle Idempotency Key Conflict (409)
    // Same key, alag currency/amount → Client ko clear error do!
    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyConflict(IdempotencyConflictException ex) {

        log.warn("Idempotency Key Conflict: {}", ex.getMessage());

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.CONFLICT.value(),          // 409 Conflict
                "Idempotency Key Conflict",
                ex.getMessage()
        );
        return new ResponseEntity<>(error, HttpStatus.CONFLICT);
    }

    // Handle Razorpay API Errors specifically
    @ExceptionHandler(RazorpayException.class)
    public ResponseEntity<ApiErrorResponse> handleRazorpayException(RazorpayException ex) {

        log.error("Razorpay Gateway Error: {}", ex.getMessage());

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.BAD_GATEWAY.value(),
                "Razorpay Payment Failed",
                "Our Indian payment gateway is currently experiencing issues. Please try again."
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_GATEWAY);
    }

    // 3. Handle absolutely everything else (NullPointers, Database down, etc)
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleException(Exception ex) {
        // ALWAYS log critical errors!
        log.error("CRITICAL SYSTEM ERROR: ", ex);

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal Server Error",
                "An unexpected error occurred. Our team has been notified."
        );
        return new ResponseEntity<>(error, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(PaymentRetryExhaustException.class)
    public ResponseEntity<ApiErrorResponse> handlePaymentRetryExhaust(PaymentRetryExhaustException ex) {
        log.error("Payment gateway unreachable after retries: {}", ex.getMessage());

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                "Service Unavailable right now",
                "Payment gateway is temporarily unavailable. Please try again in a few moments."
        );
        return new ResponseEntity<>(error, HttpStatus.SERVICE_UNAVAILABLE);
    }

    // 🛡️ Handle Circuit Breaker OPEN state
    @ExceptionHandler(PaymentCircuitOpenException.class)
    public ResponseEntity<ApiErrorResponse> handleCircuitBreakerOpen(PaymentCircuitOpenException ex) {
        log.error("Circuit Breaker triggered: {}", ex.getMessage());

        ApiErrorResponse error = new ApiErrorResponse(
                LocalDateTime.now().toString(),
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                "Payment System Temporarily Offline",
                "Due to high failure rates from our banking partner, we have temporarily paused requests to protect the system. Please try again in a few minutes."
        );
        return new ResponseEntity<>(error, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
