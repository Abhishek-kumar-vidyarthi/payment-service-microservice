package com.abhi.payment_service.service.impl;

import com.abhi.payment_service.dto.CreatePaymentRequest;
import com.abhi.payment_service.dto.PaymentResponse;
import com.abhi.payment_service.entity.PaymentOrder;
import com.abhi.payment_service.entity.PaymentStatus;
import com.abhi.payment_service.repository.PaymentOrderRepository;
import com.abhi.payment_service.service.PaymentGatewayStrategy;
import com.abhi.payment_service.service.PaymentRetryService;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.Refund;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RazorPayPaymentServiceImpl implements PaymentGatewayStrategy {

    private final PaymentOrderRepository paymentOrderRepository;
    private final PaymentRetryService paymentRetryService;

    @Value("${razorpay.api.key}")
    private String apiKey;

    @Value("${razorpay.api.secret}")
    private String apiSecret;


    @Override
    public PaymentResponse createPaymentIntent(CreatePaymentRequest request, String idempotencyKey, String secureUserId) throws Exception {
        // 🔌 Step 1: Connect backend with Razorpay using API key & secret
        RazorpayClient razorpay = new RazorpayClient(apiKey, apiSecret);

        // 💰 Step 2: Convert amount to smallest unit (paise)
        // Razorpay expects amount in paise (₹1 = 100 paise)
        long amountInPaise = (long) (request.getAmount() * 100);

        // 📦 Step 3: Create JSON request body for Razorpay order
        JSONObject orderRequest = new JSONObject();
        orderRequest.put("amount", amountInPaise);  // required
        orderRequest.put("currency", request.getCurrency().toUpperCase()); // e.g., INR
        orderRequest.put("receipt", "txn_receipt_" + System.currentTimeMillis()); // unique id

        // 🧾 Step 4: Call Razorpay API to create order
        // 🔄 Instead of making the call directly, we pipe it through our retry layer!
        // This stops Razorpay network connection issues from ruining the user's checkout experience.
        Order rzpOrder = paymentRetryService.executeWithRetry(
                "RazorpayCreateOrder",
                () -> {
                    try { 
                        return razorpay.orders.create(orderRequest); 
                    }
                    catch (Exception e) { 
                        throw new RuntimeException(e); 
                    }
                }
        );

        // 🗄️ Step 5: Save order details in our local database
        PaymentOrder mySqlOrder = new PaymentOrder();
        mySqlOrder.setAmount(request.getAmount());
        mySqlOrder.setCurrency(request.getCurrency());

        // ⚠️ IMPORTANT: This is actually Razorpay Order ID (rename later)
        mySqlOrder.setStripePaymentIntentId(rzpOrder.get("id"));

        // Initial status is PENDING (payment not done yet)
        mySqlOrder.setStatus(PaymentStatus.PENDING);
        mySqlOrder.setUserId(secureUserId);
        mySqlOrder.setOrderId(request.getOrderId());
        mySqlOrder.setIdempotencyKey(idempotencyKey);

        // Save to DB
        paymentOrderRepository.save(mySqlOrder);

        // 🔁 Step 6: Return order_id to frontend (React)
        return new PaymentResponse(rzpOrder.get("id"));

    }

    @Override
    public String getProviderName() {
        return "RAZORPAY";
    }

    @Override
    public boolean refundPayment(String transactionId, String idempotencyKey) throws Exception {
        RazorpayClient razorpay = new RazorpayClient(apiKey, apiSecret);

        // Razorpay expects a JSON object even if it's empty
        JSONObject refundRequest = new JSONObject();
        // Use idempotencyKey as the receipt identifier in Razorpay to track and prevent duplicates
        refundRequest.put("receipt", idempotencyKey);

        // 🔄 Use PaymentRetryService to retry Razorpay refunds
        // Refunds also go over the network and can fail. Let's make it robust!
        Refund refund = paymentRetryService.executeWithRetry(
            "RazorpayRefund",
            () -> {
                try { 
                    return razorpay.payments.refund(transactionId, refundRequest); 
                } catch (Exception e) { 
                    throw new RuntimeException(e); 
                }
            }
        );

        // Check if the refund API returned "processed" status
        return "processed".equals(refund.get("status"));
    }

    @Override
    public boolean submitDisputeEvidence(String disputeId, String proofOfDeliveryText) throws Exception {
        // TODO: Implement Razorpay dispute evidence submission
        return false;
    }
}
