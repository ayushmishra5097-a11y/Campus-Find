package com.campusfind.service;

import com.campusfind.config.AppConfig;
import com.campusfind.util.SimpleJson;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-dependency HTTPS transactional email sender using JDK built-in java.net.http.HttpClient.
 * Compatible with Resend (default https://api.resend.com/emails) or any equivalent JSON Bearer API.
 *
 * Works cleanly on Render free/paid tiers where outbound SMTP ports (25/465/587) are blocked.
 */
public class HttpsEmailService implements EmailService {
    private final String apiUrl;
    private final String apiKey;
    private final String fromEmail;
    private final HttpClient httpClient;

    public HttpsEmailService(AppConfig config) {
        this.apiUrl = config.getEmailApiUrl();
        this.apiKey = config.getEmailApiKey();
        this.fromEmail = config.getEmailFrom();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public void sendOtpEmail(String recipientEmail, String otpCode, int expiresMinutes) {
        String subject = "Your CampusFind verification code: " + otpCode;
        String text = "Your CampusFind email verification code is " + otpCode
                + ". It expires in " + expiresMinutes + " minutes. "
                + "If you did not request this, you can safely ignore this email.";
        sendJson(recipientEmail, subject, text);
    }

    @Override
    public void sendNotificationEmail(String recipientEmail, String subject, String bodyText) {
        sendJson(recipientEmail, subject, bodyText);
    }

    @Override
    public boolean isLiveEmailEnabled() {
        return apiKey != null && !apiKey.isBlank();
    }

    private void sendJson(String to, String subject, String text) {
        if (!isLiveEmailEnabled()) {
            System.err.println("[CampusFind HTTPS Email] EMAIL_API_KEY missing; skipped send to " + to);
            return;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("from", fromEmail);
            payload.put("to", List.of(to));
            payload.put("subject", subject);
            payload.put("text", text);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(SimpleJson.stringify(payload)))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                System.err.println("[CampusFind HTTPS Email] Failed (" + resp.statusCode() + "): " + resp.body());
            }
        } catch (Exception e) {
            System.err.println("[CampusFind HTTPS Email] Error sending to " + to + ": " + e.getMessage());
        }
    }
}
