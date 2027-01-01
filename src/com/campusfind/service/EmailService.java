package com.campusfind.service;

/**
 * Abstraction for transactional email delivery (OTP verification & handover alerts).
 */
public interface EmailService {
    void sendOtpEmail(String recipientEmail, String otpCode, int expiresMinutes, String purpose);
    void sendNotificationEmail(String recipientEmail, String subject, String bodyText);
    boolean isLiveEmailEnabled();
}
