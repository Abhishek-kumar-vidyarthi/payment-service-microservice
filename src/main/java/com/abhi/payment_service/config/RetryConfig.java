package com.abhi.payment_service.config;


import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "payment.retry")
public class RetryConfig {

    private int maxAttempts = 3;
    private long baseDelayMs = 1000L;
    private long maxDelayMs = 8000L;
    private int jitterBoundMs = 500;
}
