package com.abhi.payment_service.repository;

import com.abhi.payment_service.entity.PaymentOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, Long> {

    // We will need this custom method later when a Webhook hits our server!
    Optional<PaymentOrder> findByStripePaymentIntentId(String stripePaymentIntentId);

    Optional<PaymentOrder> findFirstByIdempotencyKey(String idempotencyKey);

}
