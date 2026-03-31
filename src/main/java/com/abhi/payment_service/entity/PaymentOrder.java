package com.abhi.payment_service.entity;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "payment_orders")
public class PaymentOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // This is crucial: Stripe will give you a unique ID representing the
    // transaction. You must save it here to match Webhooks later!
    @Column(unique = true, nullable = false)
    private String stripePaymentIntentId;
    private Double amount;

    private String currency; // e.g., "USD" or "INR"
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private LocalDateTime createdAt;
    // Automatically set the timestamp when created
    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    @Column(nullable = false)
    private String userId;
    @Column(nullable = false)
    private String orderId;

    @Column(unique = true,nullable = false)
    private String idempotencyKey;

    @Column(unique = true,nullable = true)
    private String disputeId;



}
