package com.abhi.payment_service.exception;

/**
 * ✅ Industry Standard Exception
 *
 * Yeh tab throw hota hai jab:
 * - Same Idempotency-Key bheja gaya
 * - BUT different currency / amount ke saath
 *
 * HTTP Status: 409 CONFLICT
 * (Matlab: "Key exist karti hai, lekin request match nahi karti!")
 */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String message) {
        super(message);
    }
}
