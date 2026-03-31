package com.abhi.payment_service.service;

import com.abhi.payment_service.event.PaymentSuccessEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.core.io.ClassPathResource;
import jakarta.mail.internet.MimeMessage;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final JavaMailSender mailSender;

    // @Async makes this run in the background. The user doesn't wait for the email to send!
    // This follows SOLID Principles (Single Responsibility - PaymentService doesn't do emailing)
    @Async
    @EventListener
    public void handlePaymentSuccessEvent(PaymentSuccessEvent event) {
        try {
            log.info("Sending Rich HTML payment success email to {}", event.getUserEmail());
            
            // Create a MimeMessage instead of SimpleMailMessage to support HTML and Images
            MimeMessage message = mailSender.createMimeMessage();
            // True indicates we are sending a multipart message (HTML + Images)
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            
            helper.setTo(event.getUserEmail());
            helper.setSubject("Payment Successful - Order " + event.getOrderId());
            
            // 🎨 Professional HTML Template
            String htmlContent = "<html>" +
                "<body style='font-family: Arial, sans-serif; background-color: #f4f7f6; padding: 30px; margin: 0;'>" +
                "<div style='max-width: 600px; margin: 0 auto; background: white; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 15px rgba(0,0,0,0.1);'>" +
                
                // Header Banner Image
                "<div style='text-align: center; background-color: #0f172a; padding: 0;'>" +
                "<img src='cid:paymentSuccessImg' alt='Payment Success' style='width: 100%; height: auto; display: block;'/>" +
                "</div>" +
                
                // Email Body Content
                "<div style='padding: 40px 30px; color: #333;'>" +
                "<h2 style='color: #10b981; margin-top: 0; font-size: 24px;'>Payment Confirmed!</h2>" +
                "<p style='font-size: 16px; line-height: 1.6;'>Hi there,</p>" +
                "<p style='font-size: 16px; line-height: 1.6;'>Thank you for using <b>AbhiPay</b>. We've successfully received your payment. Your transaction details are below:</p>" +
                
                // Receipt Card
                "<div style='background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 8px; padding: 20px; margin: 25px 0;'>" +
                "<p style='margin: 0 0 10px 0; font-size: 14px; color: #64748b;'>ORDER ID</p>" +
                "<p style='margin: 0 0 20px 0; font-size: 18px; font-weight: bold; color: #0f172a;'>" + event.getOrderId() + "</p>" +
                
                "<p style='margin: 0 0 10px 0; font-size: 14px; color: #64748b;'>AMOUNT PAID</p>" +
                "<p style='margin: 0; font-size: 28px; font-weight: bold; color: #10b981;'>₹" + event.getAmount() + "</p>" +
                "</div>" +
                
                "<p style='font-size: 14px; color: #64748b; margin-top: 30px;'>If you have any questions, feel free to contact our support team.</p>" +
                "</div>" +
                
                // Footer
                "<div style='background-color: #f1f5f9; padding: 20px; text-align: center; font-size: 12px; color: #94a3b8; border-top: 1px solid #e2e8f0;'>" +
                "<p style='margin: 0;'>© " + java.time.Year.now().getValue() + " AbhiPay. All rights reserved.</p>" +
                "</div>" +
                
                "</div>" +
                "</body>" +
                "</html>";

            // Set the HTML content
            helper.setText(htmlContent, true); // true = isHtml
            
            // 📎 Attach the image inline using Content-ID (cid)
            // This loads the image from src/main/resources/images/abhi-pay-success.jpg
            ClassPathResource imageResource = new ClassPathResource("images/abhi-pay-success.jpeg");
            helper.addInline("paymentSuccessImg", imageResource);
            
            mailSender.send(message);
            log.info("Rich HTML Email sent successfully to {}!", event.getUserEmail());
            
        } catch (Exception e) {
            log.error("Failed to send HTML email to {}: {}", event.getUserEmail(), e.getMessage());
        }
    }
}
