
# 💳 Payment Microservice (AbhiPay)

A highly resilient, enterprise-grade Payment Service built with **Spring Boot 3**. This microservice handles multiple payment gateways using the **Strategy Pattern** and implements modern microservice reliability patterns like **Circuit Breakers**, **Retry with Jitter**, and **Idempotency** to guarantee zero double-charges and graceful degradation during network outages.

## 🌟 Key Architectural Features

### 1. Fault Tolerance (Resilience4j Circuit Breaker)
If a payment gateway (like Stripe) goes down entirely, waiting for retries exhausts server threads and crashes the entire application.
- Integrated **Resilience4j Circuit Breaker** (`@CircuitBreaker`) to instantly block traffic ("Fast-Fail" mapping to HTTP `503 Service Unavailable`) when failure rates exceed 50%, keeping the server alive.

### 2. Smart Retry Mechanism with Jitter
Network blips shouldn't ruin the user checkout experience.
- Implemented a custom `Supplier`-based wrapper that automatically retries failed external API calls.
- Utilizes an **Exponential Backoff formula** (`1000ms * 2^attempts`) combined with **Random Jitter** (0-500ms) to prevent the "Thundering Herd" problem when thousands of requests fail and retry simultaneously.
- Contains an `isRetryable()` smart filter to distinguish between transient network issues (retry) and permanent errors like invalid cards (don't retry).

### 3. Financial Safety & Idempotency
- **Double-Charge Prevention:** The React frontend assigns a UUID as an `Idempotency-Key`. The service checks the database before hitting Stripe, and returns the previous intent if the key is reused, or a `409 Conflict` if the key is reused across mismatched currencies.
- **Robust Refunds:** Generates deterministic refund idempotency keys (`refund_for_order_{id}`) before dispatching deletion requests to Stripe. This mathematically guarantees Stripe won't deduct money twice even if an admin mashes the "Refund" button with a poor internet connection.

### 4. Asynchronous Rich HTML Email Notifications
- Uses the **Observer Pattern** (`ApplicationEventPublisher` and `@EventListener`) to decouple the payment capture logic from the SMTP sending logic.
- Methods are annotated with `@Async` to fire emails natively in background threads so the user's checkout experience is instantly unblocked.
- Mails are dispatched using `MimeMessageHelper` as styled HTML Receipts featuring embedded **Content-ID (CID)** company logos (`abhi-pay-success.jpeg`) to bypass Gmail external-image blocking security parameters.

### 5. Config Management (.env)
- Fully follows **12 Factor App principles** by injecting sensitive Stripe, Razorpay, and SMTP keys through runtime environment variables (`.env`) rather than hardcoded configuration.

## 🛠️ Tech Stack
* **Java 17** & **Spring Boot 3**
* **Database:** MySQL & Spring Data JPA
* **Gateways:** Stripe (USD) & Razorpay (INR)
* **Resilience:** Resilience4j (Circuit Breaker)
* **Design Patterns:** Strategy Pattern, Factory Pattern, Observer Pattern

## 🚀 Setup & Local Execution

1. Clone the repository.
2. Ensure you have MySQL running locally on port `3306` with a database named `payment_db`.
3. Create a `.env` file in the root directory:
```env
MAIL_USERNAME=your_gmail@gmail.com
MAIL_PASSWORD=your_gmail_app_password
```
4. Run `mvn clean install` to resolve dependencies.
5. Run the application via IDE (e.g., `PaymentServiceApplication.java`).

## 📞 API Endpoints

### 1. Create Payment
`POST /api/payments/create-intent`
- Headers: `Idempotency-Key`, `X-User-Id`
- Body: `amount`, `currency` (INR loops to Razorpay, USD loops to Stripe)

### 2. Issue Refund
`POST /api/payments/admin/refund/{orderDatabaseId}`
- Performs a robust status check to ensure the order is actually eligible before attempting a safe, idempotent refund to the respective gateway.

### 3. Webhooks
`POST /api/webhooks/stripe`
`POST /api/webhooks/razorpay`
- Securely listens to asynchronous events, verifies cryptographic payloads, updates MySQL to `SUCCESS`, and fires the async email receipt.
