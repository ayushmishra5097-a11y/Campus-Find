package com.campusfind.service;

import com.campusfind.exception.ValidationException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

/**
 * Local filesystem implementation of StorageService.
 *
 * Security upgrades (Audit S4 & S5):
 *  - Separates public item photos (`uploads/items/` -> served at `/media/items/<file>`)
 *    from private student ID cards & proof evidence (`uploads/private/` -> served ONLY
 *    via authenticated `/api/files/private/<file>`).
 *  - Validates REAL binary magic bytes (PNG, JPEG, GIF, WebP) — rejects disguised executables/HTML.
 */
public class LocalStorageService implements StorageService {
    private static final long MAX_BYTES = 5L * 1024L * 1024L;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");

    private final Path uploadsRoot;
    private final Path publicItemsDir;
    private final Path privateDir;

    public LocalStorageService(Path uploadsRoot) {
        this.uploadsRoot = uploadsRoot.toAbsolutePath().normalize();
        this.publicItemsDir = this.uploadsRoot.resolve("items");
        this.privateDir = this.uploadsRoot.resolve("private");
        try {
            Files.createDirectories(this.publicItemsDir);
            Files.createDirectories(this.privateDir);
        } catch (IOException e) {
            throw new RuntimeException("Could not initialize upload directories", e);
        }
    }

    @Override
    public String savePublicItemImage(String dataUrl) {
        String filename = saveValidatedImage(dataUrl, publicItemsDir);
        return filename.isEmpty() ? "" : "/media/items/" + filename;
    }

    @Override
    public String savePrivateEvidence(String dataUrl) {
        String filename = saveValidatedImage(dataUrl, privateDir);
        return filename.isEmpty() ? "" : "/api/files/private/" + filename;
    }

    @Override
    public boolean isPrivatePath(String path) {
        return path != null && (path.startsWith("/api/files/private/") || path.startsWith("/uploads/"));
    }

    @Override
    public Path resolveLocalFile(String path) {
        if (path == null || path.isBlank()) return null;
        String cleanName;
        Path base;
        if (path.startsWith("/media/items/")) {
            cleanName = path.substring("/media/items/".length());
            base = publicItemsDir;
        } else if (path.startsWith("/api/files/private/")) {
            cleanName = path.substring("/api/files/private/".length());
            base = privateDir;
        } else if (path.startsWith("/uploads/")) {
            // Backward compatibility for legacy files (e.g., existing user ID card photo)
            cleanName = path.substring("/uploads/".length());
            base = uploadsRoot;
        } else {
            return null;
        }

        if (cleanName.contains("/") || cleanName.contains("\\") || cleanName.contains("..")) {
            return null;
        }
        Path target = base.resolve(cleanName).normalize();
        if (!target.startsWith(base)) {
            return null;
        }
        return target;
    }

    private String saveValidatedImage(String dataUrl, Path targetDir) {
        if (dataUrl == null || dataUrl.isBlank()) return "";
        String trimmed = dataUrl.trim();
        if (!trimmed.startsWith("data:image/")) {
            throw new ValidationException("Only valid image uploads (JPG, PNG, WebP, GIF) are allowed.");
        }
        int commaIndex = trimmed.indexOf(',');
        if (commaIndex < 0) {
            throw new ValidationException("Invalid image data format.");
        }
        String header = trimmed.substring(0, commaIndex).toLowerCase();
        if (!header.contains(";base64")) {
            throw new ValidationException("Image must be Base64 encoded.");
        }
        String mimeSubtype = header.substring("data:image/".length(), header.indexOf(';'));
        String declaredExt = normalizeExtension(mimeSubtype);
        if (!ALLOWED_EXTENSIONS.contains(declaredExt)) {
            throw new ValidationException("Unsupported image format: " + mimeSubtype + ". Use JPG, PNG, WebP, or GIF.");
        }

        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(trimmed.substring(commaIndex + 1));
        } catch (IllegalArgumentException e) {
            throw new ValidationException("Corrupted Base64 image data.");
        }
        if (bytes.length == 0) {
            throw new ValidationException("Uploaded image is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ValidationException("Image exceeds maximum allowed size of 5 MB.");
        }

        // Magic-byte signature verification (prevents disguised HTML/JS/EXE uploads)
        String detectedExt = detectImageMagicBytes(bytes);
        if (detectedExt == null) {
            throw new ValidationException("Uploaded file content is not a valid JPG, PNG, WebP, or GIF image.");
        }

        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + detectedExt;
        Path target = targetDir.resolve(fileName).normalize();
        try {
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new RuntimeException("Failed to save uploaded image.", e);
        }
        return fileName;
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

    private String detectImageMagicBytes(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "png";
        }
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return "gif";
        }
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }
}
