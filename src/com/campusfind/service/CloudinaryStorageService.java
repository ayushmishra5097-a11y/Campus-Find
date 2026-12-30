package com.campusfind.service;

import com.campusfind.config.AppConfig;
import com.campusfind.util.PostgresJsonStore;
import com.campusfind.util.SimpleJson;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Persistent image adapter for deployment.
 *
 * Public listing photos are uploaded to Cloudinary. Private ID and claim evidence
 * remains behind CampusFind authorization and is stored as PostgreSQL BYTEA data.
 */
public class CloudinaryStorageService implements StorageService {
    private final AppConfig config;
    private final LocalStorageService validatorAndCache;
    private final HttpClient httpClient;

    public CloudinaryStorageService(AppConfig config) {
        this.config = config;
        if (config.getCloudinaryCloudName().isBlank()
                || config.getCloudinaryApiKey().isBlank()
                || config.getCloudinaryApiSecret().isBlank()) {
            throw new IllegalStateException("Cloudinary storage requires CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, and CLOUDINARY_API_SECRET.");
        }
        if (config.getDatabaseUrl().isBlank()) {
            throw new IllegalStateException("Cloudinary storage requires DATABASE_URL to persist private evidence.");
        }
        this.validatorAndCache = new LocalStorageService(config.getUploadsDir());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    @Override
    public String savePublicItemImage(String dataUrl) {
        String stagedPath = validatorAndCache.savePublicItemImage(dataUrl);
        if (stagedPath.isEmpty()) return "";

        Path stagedFile = validatorAndCache.resolveLocalFile(stagedPath);
        try {
            String name = stagedFile.getFileName().toString();
            String extension = extensionOf(name);
            String publicId = "campusfind/items/" + name.substring(0, name.lastIndexOf('.'));
            String publicUrl = uploadPublicImage(Files.readAllBytes(stagedFile), extension, publicId);
            Files.deleteIfExists(stagedFile);
            return publicUrl;
        } catch (Exception e) {
            throw new IllegalStateException("Could not store the item photo in Cloudinary.", e);
        } finally {
            try {
                Files.deleteIfExists(stagedFile);
            } catch (IOException e) {
                System.err.println("Warning: could not remove temporary item image: " + e.getMessage());
            }
        }
    }

    @Override
    public String savePrivateEvidence(String dataUrl) {
        String stagedPath = validatorAndCache.savePrivateEvidence(dataUrl);
        if (stagedPath.isEmpty()) return "";

        Path stagedFile = validatorAndCache.resolveLocalFile(stagedPath);
        try {
            PostgresJsonStore.writePrivateImage(
                    config.getDatabaseUrl(),
                    stagedPath,
                    contentType(stagedFile),
                    Files.readAllBytes(stagedFile)
            );
            return stagedPath;
        } catch (Exception e) {
            throw new IllegalStateException("Could not persist private evidence in PostgreSQL.", e);
        }
    }

    @Override
    public boolean isPrivatePath(String path) {
        return validatorAndCache.isPrivatePath(path);
    }

    @Override
    public Path resolveLocalFile(String path) {
        Path localPath = validatorAndCache.resolveLocalFile(path);
        if (localPath == null || !isPrivatePath(path) || Files.exists(localPath)) {
            return localPath;
        }
        try {
            byte[] image = PostgresJsonStore.readPrivateImage(config.getDatabaseUrl(), path);
            if (image == null) return localPath;
            Files.createDirectories(localPath.getParent());
            Files.write(localPath, image);
            return localPath;
        } catch (Exception e) {
            throw new IllegalStateException("Could not retrieve private evidence from PostgreSQL.", e);
        }
    }

    private String uploadPublicImage(byte[] image, String extension, String publicId) throws Exception {
        long timestamp = System.currentTimeMillis() / 1000L;
        String signature = sign(Map.of(
                "public_id", publicId,
                "timestamp", String.valueOf(timestamp)
        ));

        String boundary = "CampusFind-" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeField(body, boundary, "api_key", config.getCloudinaryApiKey());
        writeField(body, boundary, "public_id", publicId);
        writeField(body, boundary, "timestamp", String.valueOf(timestamp));
        writeField(body, boundary, "signature", signature);
        writeFile(body, boundary, image, "image." + extension, mimeType(extension));
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        URI endpoint = URI.create("https://api.cloudinary.com/v1_1/"
                + config.getCloudinaryCloudName() + "/image/upload");
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Cloudinary returned HTTP " + response.statusCode() + ".");
        }
        Map<String, Object> result = SimpleJson.parseObject(response.body());
        String secureUrl = SimpleJson.str(result, "secure_url");
        if (secureUrl.isBlank() || !secureUrl.startsWith("https://res.cloudinary.com/")) {
            throw new IOException("Cloudinary response did not contain a valid secure image URL.");
        }
        return secureUrl;
    }

    private String sign(Map<String, String> parameters) throws Exception {
        StringBuilder input = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(parameters).entrySet()) {
            if (input.length() > 0) input.append('&');
            input.append(entry.getKey()).append('=').append(entry.getValue());
        }
        input.append(config.getCloudinaryApiSecret());
        byte[] digest = MessageDigest.getInstance("SHA-1")
                .digest(input.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) hex.append(String.format("%02x", value & 0xff));
        return hex.toString();
    }

    private void writeField(ByteArrayOutputStream body, String boundary, String name, String value) throws IOException {
        body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(value.getBytes(StandardCharsets.UTF_8));
        body.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private void writeFile(ByteArrayOutputStream body,
                           String boundary,
                           byte[] bytes,
                           String filename,
                           String contentType) throws IOException {
        body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(bytes);
        body.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 ? filename.substring(dot + 1).toLowerCase() : "jpg";
    }

    private String contentType(Path file) {
        return mimeType(extensionOf(file.getFileName().toString()));
    }

    private String mimeType(String extension) {
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            default -> "image/jpeg";
        };
    }
}
