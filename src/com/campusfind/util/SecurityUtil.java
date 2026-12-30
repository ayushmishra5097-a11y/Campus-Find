package com.campusfind.util;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Cryptographic password hashing & constant-time verification using pure JDK APIs.
 *
 * Security upgrade:
 *  - New passwords use adaptive PBKDF2WithHmacSHA256 (120,000 iterations, 16-byte random salt)
 *    stored with prefix `pbkdf2$120000$<hash>`.
 *  - Legacy single-round SHA-256 hashes (existing data/users.json) still verify cleanly
 *    and are transparently upgraded to PBKDF2 on the user's next login.
 *  - Hardcoded admin passkey bypass has been REMOVED.
 */
public final class SecurityUtil {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PBKDF2_PREFIX = "pbkdf2$";
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int PBKDF2_KEY_BITS = 256;

    private SecurityUtil() {}

    public static String generateSalt() {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    public static String generateSessionToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String generateNumericCode(int digits) {
        int max = (int) Math.pow(10, digits);
        int value = RANDOM.nextInt(max);
        return String.format("%0" + digits + "d", value);
    }

    /**
     * Adaptive PBKDF2 password hash (recommended for all new passwords).
     */
    public static String hashWithSalt(String plainText, String salt) {
        try {
            byte[] saltBytes = Base64.getDecoder().decode(salt);
            PBEKeySpec spec = new PBEKeySpec(
                    (plainText != null ? plainText : "").toCharArray(),
                    saltBytes,
                    PBKDF2_ITERATIONS,
                    PBKDF2_KEY_BITS
            );
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] derived = skf.generateSecret(spec).getEncoded();
            return PBKDF2_PREFIX + PBKDF2_ITERATIONS + "$" + Base64.getEncoder().encodeToString(derived);
        } catch (IllegalArgumentException e) {
            // If salt isn't Base64, hash UTF-8 bytes safely
            return hashLegacySha256(plainText, salt);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable in JVM", e);
        }
    }

    public static boolean needsRehash(String storedHash) {
        return storedHash == null || !storedHash.startsWith(PBKDF2_PREFIX);
    }

    /**
     * Constant-time verification supporting both PBKDF2 (new) and legacy SHA-256 (existing users).
     */
    public static boolean verify(String plainText, String salt, String expectedHash) {
        if (plainText == null || salt == null || expectedHash == null || expectedHash.isEmpty()) {
            return false;
        }
        String actual;
        if (expectedHash.startsWith(PBKDF2_PREFIX)) {
            String[] parts = expectedHash.split("\\$");
            if (parts.length != 3) return false;
            try {
                int iterations = Integer.parseInt(parts[1]);
                byte[] saltBytes = Base64.getDecoder().decode(salt);
                PBEKeySpec spec = new PBEKeySpec(plainText.toCharArray(), saltBytes, iterations, PBKDF2_KEY_BITS);
                SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                byte[] derived = skf.generateSecret(spec).getEncoded();
                actual = PBKDF2_PREFIX + iterations + "$" + Base64.getEncoder().encodeToString(derived);
            } catch (Exception e) {
                return false;
            }
        } else {
            actual = hashLegacySha256(plainText, salt);
        }
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String hashLegacySha256(String plainText, String salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String combined = salt + ":" + (plainText != null ? plainText : "");
            byte[] hashed = digest.digest(combined.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable in JVM", e);
        }
    }
}
