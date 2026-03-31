package com.abhi.payment_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PaymentResponse {
    // This is the secret string the Frontend needs to render the Stripe UI
    private String clientSecret;
}