package com.abhi.payment_service.service;

import com.abhi.payment_service.dto.CreatePaymentRequest;
import com.abhi.payment_service.dto.PaymentResponse;

public interface PaymentGatewayStrategy {
    PaymentResponse createPaymentIntent(CreatePaymentRequest request, String idempotencyKey, String secureUserId) throws Exception;

    String getProviderName();

    boolean refundPayment(String transactionId, String idempotencyKey) throws Exception;

    // NEW ENTRY: Submitting proof to the bank
    boolean submitDisputeEvidence(String disputeId, String proofOfDeliveryText) throws Exception;
}
