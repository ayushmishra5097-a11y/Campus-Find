package com.campusfind.service;

import com.campusfind.config.AppConfig;
import com.campusfind.exception.CampusFindException;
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
    private final boolean brevo;
    private final String apiUrl;
    private final String apiKey;
    private final String fromEmail;
    private final HttpClient httpClient;

    public HttpsEmailService(AppConfig config) {
        this.brevo = "brevo".equals(config.getEmailProvider());
        this.apiUrl = brevo ? "https://api.brevo.com/v3/smtp/email" : config.getEmailApiUrl();
        this.apiKey = config.getEmailApiKey();
        this.fromEmail = config.getEmailFrom();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public void sendOtpEmail(String recipientEmail, String otpCode, int expiresMinutes, String purpose) {
        String action = switch (purpose) {
            case "reset" -> "password reset";
            case "login" -> "sign-in";
            default -> "registration";
        };
        String subject = "CampusFind " + action + " code";
        String text = "Your CampusFind " + action + " code is " + otpCode
                + ". It expires in " + expiresMinutes + " minutes. "
                + "If you did not request this, you can safely ignore this email.";
        if (!sendJson(recipientEmail, subject, text)) {
            throw new CampusFindException("Verification email could not be sent. Please try again later.", 502);
        }
    }

    @Override
    public void sendNotificationEmail(String recipientEmail, String subject, String bodyText) {
        if (!sendJson(recipientEmail, subject, bodyText))
            throw new CampusFindException("Email delivery failed. Please try again later.", 502);
    }

    @Override
    public boolean isLiveEmailEnabled() {
        return apiKey != null && !apiKey.isBlank()
                && fromEmail != null && !fromEmail.isBlank()
                && !fromEmail.toLowerCase(java.util.Locale.ROOT).endsWith(".local");
    }

    private boolean sendJson(String to, String subject, String text) {
        if (!isLiveEmailEnabled()) {
            System.err.println("[CampusFind HTTPS Email] Live email configuration is incomplete.");
            return false;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (brevo) {
                payload.put("sender", Map.of("name", "CampusFind", "email", fromEmail));
                payload.put("to", List.of(Map.of("email", to)));
            } else {
                payload.put("from", fromEmail);
                payload.put("to", List.of(to));
            }
            payload.put("subject", subject);
            payload.put(brevo ? "textContent" : "text", text);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header(brevo ? "api-key" : "Authorization", brevo ? apiKey : "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(SimpleJson.stringify(payload)))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                System.err.println("[CampusFind HTTPS Email] Provider request failed (HTTP "
                        + resp.statusCode() + ").");
                return false;
            }
            return true;
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            System.err.println("[CampusFind HTTPS Email] Provider request failed (" + e.getClass().getSimpleName() + ").");
            return false;
        }
    }
}
