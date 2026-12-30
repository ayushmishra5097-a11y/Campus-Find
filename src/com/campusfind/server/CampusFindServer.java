package com.campusfind.server;

import com.campusfind.config.AppConfig;
import com.campusfind.service.AbuseReportService;
import com.campusfind.service.AuthService;
import com.campusfind.service.ClaimService;
import com.campusfind.service.ItemService;
import com.campusfind.service.MatchingService;
import com.campusfind.service.NotificationService;
import com.campusfind.service.StorageService;
import com.campusfind.util.SimpleJson;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP Server built with pure Core Java (`com.sun.net.httpserver.HttpServer`).
 * Binds to HOST (`0.0.0.0`) and PORT (`$PORT` or `8080`) for Render / Docker deployment.
 */
public class CampusFindServer {
    private final HttpServer server;
    private final ExecutorService threadPool;
    private final AppConfig config;

    public CampusFindServer(AppConfig config,
                            AuthService authService,
                            ItemService itemService,
                            ClaimService claimService,
                            MatchingService matchingService,
                            NotificationService notificationService,
                            AbuseReportService abuseService,
                            StorageService storageService) throws IOException {
        this.config = config;
        this.server = HttpServer.create(new InetSocketAddress(config.getHost(), config.getPort()), 0);
        this.threadPool = Executors.newFixedThreadPool(config.getThreadPoolSize());

        Path publicDir = config.getPublicDir();
        Path publicItemsDir = config.getUploadsDir().resolve("items");

        // Lightweight health check (returns NO sensitive data)
        server.createContext("/health", exchange -> {
            byte[] body = SimpleJson.stringify(Map.of(
                    "status", "ok",
                    "service", "CampusFind"
            )).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.getResponseBody().close();
        });

        // Legacy `/uploads/*` is now gated behind authentication (protects existing private ID photos!)
        server.createContext("/uploads", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String token = "";
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (auth != null && auth.startsWith("Bearer ")) {
                token = auth.substring("Bearer ".length()).trim();
            } else {
                String cookie = exchange.getRequestHeaders().getFirst("Cookie");
                if (cookie != null) {
                    for (String part : cookie.split(";")) {
                        String p = part.trim();
                        if (p.startsWith("cf_session=")) {
                            token = p.substring("cf_session=".length()).trim();
                        }
                    }
                }
            }
            var userOpt = authService.getUserFromToken(token);
            if (userOpt.isEmpty() || !claimService.canUserAccessPrivateFile(path, userOpt.get())) {
                byte[] msg = "{\"error\":\"Authorized access required.\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                exchange.getResponseHeaders().set("X-Robots-Tag", "noindex, nofollow");
                exchange.sendResponseHeaders(userOpt.isEmpty() ? 401 : 403, msg.length);
                exchange.getResponseBody().write(msg);
                exchange.getResponseBody().close();
                return;
            }
            Path file = storageService.resolveLocalFile(path);
            if (file == null || !java.nio.file.Files.exists(file)) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            String lower = file.getFileName().toString().toLowerCase();
            String ct = lower.endsWith(".png") ? "image/png" : lower.endsWith(".webp") ? "image/webp" : lower.endsWith(".gif") ? "image/gif" : "image/jpeg";
            exchange.getResponseHeaders().set("Content-Type", ct);
            exchange.getResponseHeaders().set("Cache-Control", "private, no-store");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.getResponseBody().close();
        });

        server.createContext("/media/items", new StaticFileHandler(publicItemsDir, "/media/items", false, config.getPublicBaseUrl()));
        server.createContext("/api", new ApiHandler(
                config, authService, itemService, claimService, matchingService,
                notificationService, abuseService, storageService
        ));
        server.createContext("/", new StaticFileHandler(publicDir, "/", true, config.getPublicBaseUrl()));
        server.setExecutor(threadPool);
    }

    public void start() {
        server.start();
        System.out.println("========================================================");
        System.out.println("  CampusFind Server running (" + config.getEnv().toUpperCase() + " profile)");
        System.out.println("  Listening on : http://" + config.getHost() + ":" + config.getPort());
        System.out.println("  Public URL   : " + config.getPublicBaseUrl());
        if (config.shouldSeedDemoData()) {
            System.out.println("  Demo Student : student@campus.edu / student123");
            System.out.println("  Demo Admin   : admin@campus.edu   / admin123");
        }
        System.out.println("  Health Check : /health");
        System.out.println("========================================================");
    }

    public void stop() {
        server.stop(0);
        threadPool.shutdown();
    }
}
