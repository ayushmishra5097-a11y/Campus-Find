package com.campusfind.service;

/**
 * Development email implementation that logs emails cleanly to console.
 * Used only when APP_ENV=dev or no HTTPS email API key is configured.
 */
public class DevEmailService implements EmailService {
    @Override
    public void sendOtpEmail(String recipientEmail, String otpCode, int expiresMinutes) {
        System.out.println("[CampusFind DEV Email] OTP to " + recipientEmail
                + " -> Code: " + otpCode + " (expires in " + expiresMinutes + " mins)");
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
