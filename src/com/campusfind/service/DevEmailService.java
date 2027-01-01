package com.campusfind.service;

/**
 * Development adapter. Verification requires configured email delivery.
 * Used only when APP_ENV=dev or no HTTPS email API key is configured.
 */
public class DevEmailService implements EmailService {
    @Override
    public void sendOtpEmail(String recipientEmail, String otpCode, int expiresMinutes, String purpose) {
        throw new IllegalStateException("Configure a live email provider for verification.");
    }

    @Override
    public void sendNotificationEmail(String recipientEmail, String subject, String bodyText) {
        System.out.println("[CampusFind DEV Email] To: " + recipientEmail
                + " | Subject: " + subject + " | " + bodyText);
    }

    @Override
    public boolean isLiveEmailEnabled() {
        return false;
    }
}
