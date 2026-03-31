package com.abhi.payment_service.controller;

import com.abhi.payment_service.entity.PaymentOrder;
import com.abhi.payment_service.entity.PaymentStatus;
import com.abhi.payment_service.repository.PaymentOrderRepository;
import com.razorpay.Utils;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Dispute;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.PaymentIntent;
import com.stripe.net.Webhook;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.context.ApplicationEventPublisher;
import com.abhi.payment_service.event.PaymentSuccessEvent;

import java.util.Optional;

@RestController
@RequestMapping("/api/webhooks")
@RequiredArgsConstructor
@Slf4j  // Lombok logging
public class WebhookController {

    private final PaymentOrderRepository paymentOrderRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${stripe.webhook.secret}")
    private String stripeWebhookSecret;

    // Notice we take the payload as a raw String, not a JSON object.
    // This is required to mathematically verify Stripe's cryptographic signature!
    @PostMapping("/stripe")
    public ResponseEntity<String> handleStripeEvent(
            @RequestBody String payload,
            @RequestHeader("Stripe-Signature") String sigHeader) {
        Event event = null;
        try {
            // 1. VERIFY: Ensure this request actually came from Stripe
            event = Webhook.constructEvent(payload, sigHeader, stripeWebhookSecret);
        } catch (SignatureVerificationException e) {
            // Hacker alert! Send 400 Bad Request.
            log.error("Webhook signature verification failed.");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid signature");
        }
        // 2. CHECK THE EVENT TYPE
        EventDataObjectDeserializer dataObjectDeserializer = event.getDataObjectDeserializer();
        if (dataObjectDeserializer.getObject().isPresent()) {

            // If the payment was successful
            if ("payment_intent.succeeded".equals(event.getType())) {
                PaymentIntent intent = (PaymentIntent) dataObjectDeserializer.getObject().get();

                log.info("Payment for Intent {} SUCCEEDED", intent.getId());
                updateOrderStatus(intent.getId(), PaymentStatus.SUCCESS);
                
                // 📧 Async event triggers the Welcome Email to user in background!
                Optional<PaymentOrder> orderOpt = paymentOrderRepository.findByStripePaymentIntentId(intent.getId());
                orderOpt.ifPresent(order -> 
                    eventPublisher.publishEvent(new PaymentSuccessEvent(order.getUserId(), order.getAmount(), order.getOrderId()))
                );

            }
            // If the card was declined or failed
            else if ("payment_intent.payment_failed".equals(event.getType())) {
                PaymentIntent intent = (PaymentIntent) dataObjectDeserializer.getObject().get();

                log.info("Payment for Intent {} FAILED", intent.getId());
                updateOrderStatus(intent.getId(), PaymentStatus.FAILED);
            }
            // STRIPE DISPUTE LOGIC ⭐
            else if ("charge.dispute.created".equals(event.getType())) {

                Dispute stripeDispute = (Dispute) dataObjectDeserializer.getObject().get();

                String paymentIntentId = stripeDispute.getPaymentIntent();

                String disputeId = stripeDispute.getId();

                log.warn("ALERT! User disputed Stripe charge with their bank: {}", disputeId);

                // call method which save both status,disputeId
                updateOrderDispute(paymentIntentId,disputeId);

            }

        }
        // Always return 200 OK so Stripe knows you received the message.
        // If you don't return 200, Stripe will keep trying to send the message for 3 days!
        return ResponseEntity.ok("Received");
    }
    // A helper method to easily update the database
    private void updateOrderStatus(String intentId, PaymentStatus status) {
        Optional<PaymentOrder> orderOpt = paymentOrderRepository.findByStripePaymentIntentId(intentId);

        if (orderOpt.isPresent()) {
            PaymentOrder order = orderOpt.get();
            order.setStatus(status);
            paymentOrderRepository.save(order);
            log.info("Updated Database Order {} to {}", order.getId(), status);
        } else {
            log.warn("Stripe sent us an Intent ID we don't have in our database: {}", intentId);
        }
    }
     //-----------------------------------------------------------------------
    // NEW: HELPER METHOD specifically for saving the Dispute ID

    private void updateOrderDispute(String paymentIntentId, String disputeId) {
        Optional<PaymentOrder> orderOpt = paymentOrderRepository.findByStripePaymentIntentId(paymentIntentId);
        if (orderOpt.isPresent()) {
            PaymentOrder order = orderOpt.get();
            order.setStatus(PaymentStatus.DISPUTED);
            order.setDisputeId(disputeId);
            paymentOrderRepository.save(order);
            log.info("Order {} marked as DISPUTED with True Dispute ID: {}", order.getId(), disputeId);
        } else{
            log.warn("Dispute received for unknown an Order: {}", paymentIntentId);
        }
    }
    //-----------------------------------------------------------------------

    @Value("${razorpay.webhook.secret}")
    private String razorpayWebhookSecret;

    @PostMapping("/razorpay")
    public ResponseEntity<String> handleRazorpayEvent(
            @RequestBody String payload,
            // Razorpay sends their cryptographic signature in this specific header!
            @RequestHeader("x-razorpay-signature") String signature

    ){

        try {
            // 1. VERIFY: Ensure this request actually came from Razorpay's servers!

            Utils.verifyWebhookSignature(payload,signature,razorpayWebhookSecret);

            // it return plain strinh so use jsonobject
            JSONObject event = new JSONObject(payload);
            String eventName = event.getString("event");

            JSONObject payloadData = event.getJSONObject("payload").getJSONObject("payment").getJSONObject("entity");

            String razorpayOrderId = payloadData.getString("order_id");

            // 3. HANDLE THE EVENT TYPE
            if("payment.captured".equals(eventName)){
                log.info("Razorpay Payment SUCCEEDED: {}", razorpayOrderId);

                updateOrderStatus(razorpayOrderId, PaymentStatus.SUCCESS);

                // 📧 Async event triggers the Welcome Email to user in background!
                Optional<PaymentOrder> orderOpt = paymentOrderRepository.findByStripePaymentIntentId(razorpayOrderId);
                orderOpt.ifPresent(order -> 
                    eventPublisher.publishEvent(new PaymentSuccessEvent(order.getUserId(), order.getAmount(), order.getOrderId()))
                );
            }

            else if("payment.failed".equals(eventName)){
                log.error("Razorpay Payment FAILED: {}", razorpayOrderId);

                updateOrderStatus(razorpayOrderId, PaymentStatus.FAILED);
            }
            // RAZORPAY Dispute Logic ⭐
            else if ("payment.dispute.created".equals(eventName)) {
                JSONObject disputeEntity = event.getJSONObject("payload").getJSONObject("dispute").getJSONObject("entity");

                String razorpayPaymentId= disputeEntity.getString("payment_id");
                String disputeId = disputeEntity.getString("dispute_id");
                log.warn("ALERT! User disputed Razorpay charge with their bank: {}", disputeId);
                updateOrderDispute(razorpayPaymentId,disputeId);
            }
            return ResponseEntity.ok("Received");
        } catch(Exception e){
            log.error("HACKER ALERT: Invalid Razorpay webhook signature!");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid signature");
        }
    }
}