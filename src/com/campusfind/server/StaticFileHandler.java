package com.campusfind.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;

/**
 * Serves static frontend assets, public item images (`/media/items/*`),
 * and SEO files (`robots.txt`, `sitemap.xml`) with dynamic PUBLIC_BASE_URL injection.
 *
 * Security upgrades:
 *  - Path traversal protection (`target.startsWith(baseDir)`)
 *  - Security headers (`X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`)
 *  - Sensible `Cache-Control` headers for faster mobile/desktop loading
 */
public class StaticFileHandler implements HttpHandler {
    private static final Map<String, String> MIME_TYPES = Map.ofEntries(
            Map.entry("html", "text/html; charset=UTF-8"),
            Map.entry("css",  "text/css; charset=UTF-8"),
            Map.entry("js",   "application/javascript; charset=UTF-8"),
            Map.entry("json", "application/json; charset=UTF-8"),
            Map.entry("svg",  "image/svg+xml"),
            Map.entry("png",  "image/png"),
            Map.entry("jpg",  "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("gif",  "image/gif"),
            Map.entry("ico",  "image/x-icon"),
            Map.entry("txt",  "text/plain; charset=UTF-8"),
            Map.entry("xml",  "application/xml; charset=UTF-8"),
            Map.entry("webmanifest", "application/manifest+json; charset=UTF-8")
    );

    private final Path baseDir;
    private final String urlPrefix;
    private final boolean spaFallback;
    private final String publicBaseUrl;

    public StaticFileHandler(Path baseDir, String urlPrefix, boolean spaFallback, String publicBaseUrl) {
        this.baseDir = baseDir.toAbsolutePath().normalize();
        this.urlPrefix = urlPrefix;
        this.spaFallback = spaFallback;
        this.publicBaseUrl = publicBaseUrl != null ? publicBaseUrl : "http://localhost:8080";
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
        exchange.getResponseHeaders().set("Cross-Origin-Opener-Policy", "same-origin-allow-popups");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; " +
                "form-action 'self'; script-src 'self' https://accounts.google.com/gsi/client; " +
                "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/style; " +
                "frame-src https://accounts.google.com/gsi/; " +
                "img-src 'self' data: https://res.cloudinary.com; connect-src 'self' https://accounts.google.com/gsi/");
        exchange.getResponseHeaders().set("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        if (publicBaseUrl.regionMatches(true, 0, "https://", 0, "https://".length())) {
            exchange.getResponseHeaders().set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }

        String rawPath = exchange.getRequestURI().getPath();
        String relPath = rawPath.startsWith(urlPrefix) ? rawPath.substring(urlPrefix.length()) : rawPath;
        if (relPath.startsWith("/")) relPath = relPath.substring(1);
        if (relPath.isEmpty() && spaFallback) {
            relPath = "index.html";
        }

        Path target = baseDir.resolve(relPath).normalize();
        if (!target.startsWith(baseDir)) {
            sendText(exchange, 403, "Forbidden");
            return;
        }
        if (!Files.exists(target) || Files.isDirectory(target)) {
            if (spaFallback && !looksLikeAssetPath(relPath)) {
                target = baseDir.resolve("index.html");
            } else {
                sendText(exchange, 404, "File not found");
                return;
            }
        }

        String fileName = target.getFileName().toString().toLowerCase();
        String contentType = detectContentType(fileName);
        byte[] content;

        if (fileName.equals("index.html") || fileName.equals("robots.txt") || fileName.equals("sitemap.xml")
                || fileName.endsWith(".css") || fileName.endsWith(".js")) {
            String text = Files.readString(target, StandardCharsets.UTF_8);
            text = text.replace("http://localhost:8080", publicBaseUrl);
            if (fileName.equals("index.html")) {
                text = text.replace("__STYLES_VERSION__", assetVersion(baseDir.resolve("styles.css")));
                text = text.replace("__APP_VERSION__", assetVersion(baseDir.resolve("app.js")));
            }
            content = text.getBytes(StandardCharsets.UTF_8);
            if ((fileName.endsWith(".css") || fileName.endsWith(".js"))
                    && hasCurrentAssetVersion(exchange, target)) {
                exchange.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
            } else {
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            }
        } else {
            content = Files.readAllBytes(target);
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
        }

        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, content.length);
        exchange.getResponseBody().write(content);
        exchange.getResponseBody().close();
    }

    private boolean looksLikeAssetPath(String path) {
        int lastSlash = path.lastIndexOf('/');
        return path.substring(lastSlash + 1).contains(".");
    }

    private boolean hasCurrentAssetVersion(HttpExchange exchange, Path asset) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        return query != null && query.equals("v=" + assetVersion(asset));
    }

    private String assetVersion(Path asset) throws IOException {
        byte[] content = Files.readString(asset, StandardCharsets.UTF_8)
                .replace("http://localhost:8080", publicBaseUrl)
                .getBytes(StandardCharsets.UTF_8);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required for static asset versioning.", e);
        }
    }

    private String detectContentType(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot >= 0 && dot < filename.length() - 1) {
            String ext = filename.substring(dot + 1).toLowerCase();
            return MIME_TYPES.getOrDefault(ext, "application/octet-stream");
        }
        return "application/octet-stream";
    }

    private void sendText(HttpExchange exchange, int code, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(code, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.getResponseBody().close();
    }
}
