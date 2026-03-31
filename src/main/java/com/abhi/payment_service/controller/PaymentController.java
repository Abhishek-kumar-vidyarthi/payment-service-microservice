package com.abhi.payment_service.controller;

import com.abhi.payment_service.dto.CreatePaymentRequest;
import com.abhi.payment_service.dto.PaymentResponse;
import com.abhi.payment_service.entity.PaymentOrder;
import com.abhi.payment_service.entity.PaymentStatus;
import com.abhi.payment_service.exception.IdempotencyConflictException;
import com.abhi.payment_service.repository.PaymentOrderRepository;
import com.abhi.payment_service.service.PaymentGatewayFactory;
import com.abhi.payment_service.service.PaymentGatewayStrategy;
import com.abhi.payment_service.service.impl.StripePaymentServiceImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor   // Auto-injects our PaymentService
@CrossOrigin(origins = "*")
public class PaymentController {

    private final PaymentGatewayFactory paymentGatewayFactory;
    private final PaymentOrderRepository paymentOrderRepository;

    @PostMapping("/create-intent")
    public ResponseEntity<PaymentResponse> createPaymentIntent(@Valid @RequestBody CreatePaymentRequest request,
                                                               // 1. Force React to send this unique string in exactly this header!
                                                               @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                               @RequestHeader("X-User-Id") String secureUserId
                                                               ) throws Exception {


           // CHECK THE DATABASE FIRST! Has the user clicked the button already?
            Optional<PaymentOrder> existingOrder = paymentOrderRepository.findFirstByIdempotencyKey(idempotencyKey);

            if (existingOrder.isPresent()) {

                PaymentOrder existing = existingOrder.get();

                // ✅ INDUSTRY STANDARD FIX: Currency mismatch check!
                // Same key + alag currency = CONFLICT (409)
                // Iska matlab client ne galti se same key reuse ki
                if (!existing.getCurrency().equalsIgnoreCase(request.getCurrency())) {
                    throw new IdempotencyConflictException(
                        "Idempotency key '" + idempotencyKey + "' was already used " +
                        "with currency '" + existing.getCurrency().toUpperCase() + "'. " +
                        "Use a new unique Idempotency-Key for '" + request.getCurrency().toUpperCase() + "' payment."
                    );
                }

                System.out.println("Duplicate request blocked! Returning old transaction.");
                // Same key + same currency = Safe duplicate → return old response
                return ResponseEntity.ok(new PaymentResponse(existing.getStripePaymentIntentId()));
            }
            //  If it is a completely new click, proceed normally:
            // 2. THE MAGIC: Ask the factory which Gateway to use based on the JSON currency
            PaymentGatewayStrategy strategy = paymentGatewayFactory.getStrategy(request.getCurrency());

            // 3. Execution: If it's INR, this line runs Razorpay code. If USD, it runs Stripe!
            PaymentResponse response = strategy.createPaymentIntent(request,idempotencyKey,secureUserId);

            return ResponseEntity.ok(response);


    }

    @PostMapping("/admin/refund/{orderDatabaseId}")
    public ResponseEntity<String> issueRefund(@PathVariable Long orderDatabaseId){

        try{
            // 🔍 Step 1: Fetch order from database using ID
            Optional<PaymentOrder> orderOpt = paymentOrderRepository.findById(orderDatabaseId);
            if (orderOpt.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            PaymentOrder order = orderOpt.get();
            // 🛂 Step 2: ROBUST STATUS CHECKS
            // Do not refund if already refunded!
            if (order.getStatus() == PaymentStatus.REFUNDED) {
                return ResponseEntity.badRequest().body("Order is already refunded.");
            }
            // Only SUCCESS and DISPUTED payments can be refunded (You cannot refund PENDING or FAILED)
            if (order.getStatus() != PaymentStatus.SUCCESS && order.getStatus() != PaymentStatus.DISPUTED) {
                return ResponseEntity.badRequest().body("Order is not eligible for refund. Current status: " + order.getStatus());
            }

            // 🔁 Step 3: Select correct payment gateway (Stripe / Razorpay)
            PaymentGatewayStrategy strategy = paymentGatewayFactory.getStrategy(order.getCurrency());

            // 🛡️ Step 4: Generate a unique Idempotency Key for this specific refund
            // If the admin clicks "Refund" 3 times in panic, Stripe will only process it ONCE
            String refundIdempotencyKey = "refund_for_order_" + order.getId();

            // 💸 Step 5: Call refund method using transaction ID and Idempotency Key
            // (Stripe → paymentIntentId, Razorpay → payment_id)
            boolean refundSuccess = strategy.refundPayment(order.getStripePaymentIntentId(), refundIdempotencyKey);

            if(refundSuccess){
                order.setStatus(PaymentStatus.REFUNDED);
                paymentOrderRepository.save(order);
                return ResponseEntity.ok("Successfully refunded amount to user: " + order.getUserId());
            } else{
                return ResponseEntity.internalServerError().body("Gateway rejected refund.");
            }

        } catch (Exception e){
            return ResponseEntity.badRequest().body("Error: " + e.getMessage());
        }
    }
//------------------------------------------------------------------------------
    // ADMIN ONLY: FIGHT A DISPUTE

    @PostMapping("/admin/disputes/{orderDatabaseId}/fight")
    public ResponseEntity<String> fightDispute(@PathVariable Long orderDatabaseId, @RequestBody String evidenceText){
        try{
            // 1. Find the MySQL PaymentOrder using your primary key ID
            Optional<PaymentOrder> orderOpt = paymentOrderRepository.findById(orderDatabaseId);
            if (orderOpt.isEmpty()) {
                return ResponseEntity.notFound().build();
            }
            PaymentOrder order = orderOpt.get();
            // 2. Validate that this order is actually DISPUTED and has the dp_xxx DisputeID saved
            if(order.getStatus() != PaymentStatus.DISPUTED || order.getDisputeId()== null){
                return ResponseEntity.badRequest().body("Order is not eligible for dispute.");
            }
            // 3. FACTORY ROUTING: Figure out if this money is in Stripe or Razorpay!
            PaymentGatewayStrategy strategy = paymentGatewayFactory.getStrategy(order.getCurrency());

            // 4. THE FIGHT: Pass the TRUE disputeId to the gateway along with the FedEx text!
            boolean evidenceAccepted = strategy.submitDisputeEvidence(order.getDisputeId(), evidenceText);

            if(evidenceAccepted){
                return ResponseEntity.ok("Success! Evidence submitted to the Bank. The dispute is under review.");
            }else {
                return ResponseEntity.internalServerError().body("Evidence submission failed or was rejected.");
            }

        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error: " + e.getMessage());
        }
    }

//    @Autowired
//    private org.springframework.context.ApplicationEventPublisher eventPublisher;
//
//    // 🚀 TEMPORARY TEST ENDPOINT: Delete this before going to production!
//    @GetMapping("/test-email")
//    public ResponseEntity<String> testEmail() {
//        // We will fake an order for 999 Rupees and send it to your email
//        // Make sure to replace "your-email@gmail.com" with your actual inbox!
//        com.abhi.payment_service.event.PaymentSuccessEvent fakeEvent =
//                new com.abhi.payment_service.event.PaymentSuccessEvent("abhishekvidyarthi595@gmail.com", 999.00, "ORD_TEST_8829");
//
//        eventPublisher.publishEvent(fakeEvent);
//
//        return ResponseEntity.ok("Async Email Event Published! Check your Spring Boot console and your Gmail Inbox.");
//    }



}
