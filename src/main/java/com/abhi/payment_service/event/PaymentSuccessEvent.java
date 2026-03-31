package com.abhi.payment_service.event;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Event generated when a payment completely succeeds.
 * Used by NotificationService to send an email asynchronously.
 */
@Data
@AllArgsConstructor
public class PaymentSuccessEvent {
    private String userEmail;
    private Double amount;
    private String orderId;
}
