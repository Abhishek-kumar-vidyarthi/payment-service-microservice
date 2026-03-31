package com.abhi.payment_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CreatePaymentRequest {

    @NotNull(message = "Amount cannot be null")
    @Min(value = 1, message = "Amount must be at least 1")
    private Double amount;

    @NotBlank(message = "Currency cannot be blank")
    private String currency;

    // The ID from your Auth Service database
//    @NotBlank(message = "User ID cannot be blank. Only logged in users can pay!")
//    private String userId;

    // The Cart/Invoice ID they are paying for
    @NotBlank(message = "Order ID cannot be blank.")
    private String orderId;

}
