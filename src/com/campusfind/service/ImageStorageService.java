package com.campusfind.service;

import com.campusfind.exception.ValidationException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

/**
 * Validates and persists uploaded images (from Base64 data URLs) into `uploads/`.
 *
 * Core Java concepts:
 *  - Base64 decoding into raw byte[]
 *  - Java NIO (`Files.createDirectories`, `Files.write`)
 *  - Input validation (allowed MIME types & max 5 MB size limit)
 */
public class ImageStorageService {
    private static final long MAX_BYTES = 5L * 1024L * 1024L; // 5 MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");

    private final Path uploadsDir;

    public ImageStorageService(Path uploadsDir) {
        this.uploadsDir = uploadsDir;
        try {
            Files.createDirectories(uploadsDir);
        } catch (IOException e) {
            throw new RuntimeException("Could not create uploads directory: " + uploadsDir, e);
        }
    }

    /**
     * Accepts a browser Data URL like `data:image/png;base64,iVBORw0K...`
     * Decodes it, validates extension and size, saves to disk, and returns `/uploads/<file>`.
     */
    public String saveDataUrl(String dataUrl) {
        if (dataUrl == null || dataUrl.isBlank()) {
            return "";
        }
        String trimmed = dataUrl.trim();
        if (!trimmed.startsWith("data:image/")) {
            throw new ValidationException("Only valid image uploads (JPG, PNG, WebP, GIF) are allowed.");
        }

        int commaIndex = trimmed.indexOf(',');
        if (commaIndex < 0) {
            throw new ValidationException("Invalid image data format.");
        }

        String header = trimmed.substring(0, commaIndex).toLowerCase(); // e.g., data:image/jpeg;base64
        if (!header.contains(";base64")) {
            throw new ValidationException("Image must be Base64 encoded.");
        }

        String mimeSubtype = header.substring("data:image/".length(), header.indexOf(';'));
        String extension = normalizeExtension(mimeSubtype);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new ValidationException("Unsupported image format: " + mimeSubtype + ". Use JPG, PNG, WebP, or GIF.");
        }

        String base64Payload = trimmed.substring(commaIndex + 1);
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Payload);
        } catch (IllegalArgumentException e) {
            throw new ValidationException("Corrupted Base64 image data.");
        }

        if (bytes.length == 0) {
            throw new ValidationException("Uploaded image is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ValidationException("Image exceeds maximum allowed size of 5 MB.");
        }

        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path target = uploadsDir.resolve(fileName).normalize();
        if (!target.startsWith(uploadsDir.normalize())) {
            throw new ValidationException("Invalid upload file path.");
        }

        try {
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new RuntimeException("Failed to save uploaded image.", e);
        }

        return "/uploads/" + fileName;
    }

    private String normalizeExtension(String mimeSubtype) {
        return switch (mimeSubtype) {
            case "jpeg", "jpg" -> "jpg";
            case "png" -> "png";
            case "webp" -> "webp";
            case "gif" -> "gif";
            default -> mimeSubtype;
        };
    }
}
