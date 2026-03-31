package com.abhi.payment_service.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentGatewayFactory {

    // 🔹 Spring automatically injects ALL implementations of PaymentGatewayStrategy
    // Example: [StripePaymentServiceImpl, RazorPayPaymentServiceImpl]
    private final List<PaymentGatewayStrategy> strategies;

    public PaymentGatewayStrategy getStrategy(String currency){

        // 🔹 Default provider is Stripe (for non-INR currencies like USD, EUR, etc.)
        String targetProviderName = "STRIPE";

        // 🔹 If currency is INR → use Razorpay
        if("inr".equalsIgnoreCase(currency)){
            targetProviderName = "RAZORPAY";
        }

        // 🔁 Loop through all available strategies (Stripe, Razorpay, etc.)
        for(PaymentGatewayStrategy strategy : strategies){

            // 🔍 Check if current strategy matches required provider
            if(strategy.getProviderName().equals(targetProviderName)){

                // ✅ Return the matching implementation
                return strategy;
            }
        }

        // ❌ If no matching strategy found → throw error
        throw new IllegalArgumentException("No Payment Gateway found for currency: " + currency);
    }


}



//“I implemented a Strategy pattern where each payment gateway (Stripe, Razorpay) has its own implementation. A Factory class dynamically selects the appropriate strategy based on currency. This makes the system extensible, loosely coupled, and follows SOLID principles.”