package com.abhi.payment_service.service.impl;

import com.abhi.payment_service.dto.CreatePaymentRequest;
import com.abhi.payment_service.dto.PaymentResponse;
import com.abhi.payment_service.entity.PaymentOrder;
import com.abhi.payment_service.entity.PaymentStatus;
import com.abhi.payment_service.repository.PaymentOrderRepository;
import com.abhi.payment_service.service.PaymentGatewayStrategy;
import com.abhi.payment_service.service.PaymentRetryService;
import com.stripe.Stripe;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import jakarta.annotation.PostConstruct;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StripePaymentServiceImpl implements PaymentGatewayStrategy {

    private final PaymentOrderRepository paymentOrderRepository;
    private final PaymentRetryService paymentRetryService;

    // Stripe secret key (from application.properties)
    @Value("${stripe.api.key}")
    private String stripeApiKey;

    // Runs once when application starts
    // Sets global API key for Stripe SDK
    @PostConstruct
    public void initStripe(){
        Stripe.apiKey = stripeApiKey;
    }

    @Override
    public PaymentResponse createPaymentIntent(CreatePaymentRequest request, String idempotencyKey,String secureUserId) throws Exception{

        // STEP 1: Convert amount to smallest unit (Stripe requirement)
        // Example: ₹100 → 10000 (paise)
        long amountInSmallestUnit = (long) (request.getAmount() * 100);

        // STEP 2: Build Stripe PaymentIntent request
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(amountInSmallestUnit)   // amount in smallest unit
                .setCurrency(request.getCurrency().toLowerCase()) // "inr"
                .build();

        // 🔄 STEP 3: Instead of a direct call, we use our Retry mechanism!
        // This will call the Stripe API and attempt up to 3 times if there is a network glitch.
        PaymentIntent intent = paymentRetryService.executeWithRetry(   
                "StripeCreatePaymentIntent", // For logs, so we know what's retrying
                () -> {
                    try { 
                        return PaymentIntent.create(params); 
                    }
                    catch (Exception e) { 
                        throw new RuntimeException(e); 
                    }
                }
        );

        // 🗄️ STEP 4: Save payment details in our MySQL Database (IMPORTANT for tracking)
        PaymentOrder order = new PaymentOrder();
        order.setAmount(request.getAmount()); // original amount
        order.setCurrency(request.getCurrency());
        order.setStripePaymentIntentId(intent.getId()); // unique Stripe ID
        order.setStatus(PaymentStatus.PENDING); // payment not completed yet
        order.setUserId(secureUserId);
        order.setOrderId(request.getOrderId());
        order.setIdempotencyKey(idempotencyKey);

        paymentOrderRepository.save(order);

        // STEP 5: Send clientSecret to frontend
        // Frontend will use this to complete payment via Stripe SDK
        return new PaymentResponse(intent.getClientSecret());
    }

    @Override
    public String getProviderName() {
        return "STRIPE";
    }

    @Override
    public boolean refundPayment(String transactionId, String idempotencyKey) throws Exception {

        // Tell Stripe to return the money for this transaction ID
        RefundCreateParams params = RefundCreateParams.builder()
                .setPaymentIntent(transactionId)
                .build();
                
        // 🛡️ Pass the idempotency key in request options to prevent double-refunds!
        com.stripe.net.RequestOptions options = com.stripe.net.RequestOptions.builder()
                .setIdempotencyKey(idempotencyKey)
                .build();
                
        // 🔄 Call Stripe Refund API using our clever Retry mechanism
        // Just like creating an intent, we retry refunds if the network fails.
        Refund refund = paymentRetryService.executeWithRetry(
            "StripeRefund",
            () -> {
                try { return Refund.create(params, options); }
                catch (Exception e) { throw new RuntimeException(e); }
            }
        );

        // "succeeded" tells us Stripe processed it successfully
        return "succeeded".equals(refund.getStatus());
    }

    @Override
    public boolean submitDisputeEvidence(String disputeId, String proofOfDeliveryText) throws Exception {
        // TODO: Implement Stripe dispute evidence submission
        return false;
    }
}
