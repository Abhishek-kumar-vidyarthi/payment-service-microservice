package com.abhi.payment_service.service;

import com.abhi.payment_service.exception.PaymentRetryExhaustException;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.RateLimitException;
import com.stripe.exception.StripeException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Random;
import java.util.function.Supplier;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import com.abhi.payment_service.exception.PaymentCircuitOpenException;

@Service
@Slf4j // Allows us to use log.info(), log.error() for tracking
public class PaymentRetryService {

    // MAXIMUM 3 ATTEMPTS allowed before we give up.
    private static final int MAX_ATTEMPTS = 3;
    // We will start by waiting 1 second when the first failure happens.
    private static final long BASE_DELAY_MS = 1000L;
    // We will never wait more than 8 seconds (Caps the maximum delay).
    private static final long MAX_DELAY_MS = 8000L;
    // Adds a tiny random delay between 0 and 500 milliseconds (called Jitter).
    private static final int JITTER_BOUND_MS = 500;

    // Helps us generate the random jitter delay
    private final Random random = new Random();

    /**
     * This generic method executes any given code block (Supplier), catching errors 
     * and retrying it based on exponential backoff and jitter.
     * ⚡ NEW: We wrap this entire method with a Circuit Breaker.
     * If 50% of the last requests failed, the Circuit OPENS.
     */
    @CircuitBreaker(name = "paymentGatewayCB", fallbackMethod = "circuitBreakerFallback")
    public <T> T executeWithRetry(String operationName, Supplier<T> supplier)  throws Exception {
        int attempts = 0;
        Exception lastException = null; // Stores the last error in case all attempts fail
        
        // Loop runs until max attempts hit (e.g., 3 times)
        while (attempts < MAX_ATTEMPTS) {
            attempts++;

            try {
                // Log what attempt number we are on right now
                log.info("[RETRY] {} - Attempt {}/{}", operationName, attempts, MAX_ATTEMPTS);
                
                // 👉 This is where the ACTUAL Stripe or RazorPay API call happens!
                T result = supplier.get();
                
                // If we succeeded on 2nd or 3rd try, we log it for analytics
                if (attempts > 1) {
                    log.info("[RETRY] {} - Succeeded on attempt {}", operationName, attempts);
                }
                
                // ✅ Return the successful result! Method ends here if no error.
                return result;
                
            } catch (Exception ex) {
                lastException = ex; // Remember the error
                
                // 🛑 STEP 1: Check if the error is temporary (Transient).
                // If it is a permanent error (like wrong card details), we DON'T retry!
                if (!isRetryable(ex)) {
                    log.warn("[RETRY] {} - Non-retryable error: {}. Failing immediately.",
                            operationName, ex.getMessage());
                    throw ex; // Stop retrying immediately and throw error Back to user.
                }
                
                // 🛑 STEP 2: If we are on attempt 3 and it failed, we give up.
                if (attempts >= MAX_ATTEMPTS) {
                    log.error("[RETRY] {} - All {} attempts exhausted. Last error: {}",
                            operationName, MAX_ATTEMPTS, ex.getMessage());
                    break; // Exits the while loop, leading to the exhaust exception outside.
                }
                
                // 📈 STEP 3: Calculate Exponential Backoff Delay (Wait Time)
                // Attempt 1 fails: Math.pow(2, 1-1) = 2^0 = 1 -> 1000ms * 1 = 1 sec
                // Attempt 2 fails: Math.pow(2, 2-1) = 2^1 = 2 -> 1000ms * 2 = 2 sec
                // Attempt 3 fails: loop exits before getting here.
                long exponentialDelay = (long) (BASE_DELAY_MS * Math.pow(2, attempts - 1));
                
                // Make sure wait time doesn't exceed 8 seconds (Capping)
                long cappedDelay = Math.min(exponentialDelay, MAX_DELAY_MS);
                
                // 🎲 STEP 4: Add Random Jitter (Noise) to prevent thundering herd problem
                long jitter = random.nextInt(JITTER_BOUND_MS); // Adds 0 to 500 ms 
                long totalDelay = cappedDelay + jitter;
                
                log.warn("[RETRY] {} - Attempt {} failed: {}. Retrying in {}ms...",
                        operationName, attempts, ex.getMessage(), totalDelay);
                        
                // ⏳ Wait here completely until the total delay passes... then loop runs again!
                Thread.sleep(totalDelay);
            }
        }
        
        // If while loop finished all attempts and we are here, throw Custom Exception (503 status)
        throw new PaymentRetryExhaustException(
                "Payment gateway call '" + operationName + "' failed after " +
                        MAX_ATTEMPTS + " attempts. Last error: " + lastException.getMessage(),
                lastException
        );
    }

    /**
     * This intelligent method checks if the exception means we should attempt again.
     */
    private boolean isRetryable(Exception ex) {
        // Stripe: Temporary Network issue between our server and Stripe
        if (ex instanceof ApiConnectionException) return true;
        // Stripe: We sent too many requests very quickly (HTTP 429)
        if (ex instanceof RateLimitException) return true;
        
        // ❌ Stripe: Customer credit card was declined! No point retrying.
        if (ex instanceof com.stripe.exception.CardException) return false;
        // ❌ Stripe: Invalid API Key or Secret! It won't work on 2nd try either.
        if (ex instanceof com.stripe.exception.AuthenticationException) return false;
        // ❌ Stripe: Bad data sent (like missing amount)
        if (ex instanceof com.stripe.exception.InvalidRequestException) return false;
        
        // Generic Stripe Error: Only retry if it's a 500/502/503 (Stripe server error)
        if (ex instanceof StripeException) {
            StripeException se = (StripeException) ex;
            return se.getStatusCode() != null && se.getStatusCode() >= 500;
        }
        
        // Temporary network timeout/disconnect internally.
        if (ex instanceof IOException) return true;
        // Basic check for any Razorpay exception that tells us to re-attempt.
        if (ex.getClass().getSimpleName().equals("RazorpayException")) return true;
        
        // If error is unknown, don't risk retrying. Just fail.
        return false;
    }

    /**
     * 🛡️ CIRCUIT BREAKER FALLBACK METHOD
     * This only runs if the Circuit Breaker is OPEN.
     * Instead of waiting for 3 retries (wasting time), it instantly returns an error
     * to protect the gateway.
     */
    public <T> T circuitBreakerFallback(String operationName, Supplier<T> supplier, CallNotPermittedException ex) throws Exception {
        log.error("💥 CIRCUIT BREAKER OPEN! Fast-failing operation: {}", operationName);
        throw new PaymentCircuitOpenException("Payment Gateway is highly unstable right now. The request was blocked immediately to prevent cascading failures. Please try again in a few minutes.");
    }
    
    // Fallback for general exceptions (pass them down normally)
    public <T> T circuitBreakerFallback(String operationName, Supplier<T> supplier, Exception ex) throws Exception {
        // Just let original exception propagate (no circuit breaker tripped)
        throw ex;
    }
}
