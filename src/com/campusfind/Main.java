package com.campusfind;

import com.campusfind.config.AppConfig;
import com.campusfind.repository.FileAbuseReportRepository;
import com.campusfind.repository.FileClaimRepository;
import com.campusfind.repository.FileItemRepository;
import com.campusfind.repository.FileNotificationRepository;
import com.campusfind.repository.FileUserRepository;
import com.campusfind.server.CampusFindServer;
import com.campusfind.service.AbuseReportService;
import com.campusfind.service.AuthService;
import com.campusfind.service.ClaimService;
import com.campusfind.service.CloudinaryStorageService;
import com.campusfind.service.DevEmailService;
import com.campusfind.service.EmailService;
import com.campusfind.service.HttpsEmailService;
import com.campusfind.service.ItemService;
import com.campusfind.service.LocalStorageService;
import com.campusfind.service.MatchingService;
import com.campusfind.service.NotificationService;
import com.campusfind.service.StorageService;
import com.campusfind.util.SeedDataLoader;
import com.campusfind.util.PostgresJsonStore;
import com.campusfind.util.SimpleJson;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Entry point for the CampusFind Core Java web application.
 * Uses manual Dependency Injection wired from `AppConfig`.
 */
public class Main {
    public static void main(String[] args) {
        AppConfig config = AppConfig.load();
        boolean migrateOnly = args.length > 0 && "--migrate-data".equals(args[0]);
        if (args.length > 0 && !migrateOnly) {
            try {
                System.setProperty("PORT", args[0]);
            } catch (Exception ignored) {}
        }

        try {
            if (config.isProd() && !migrateOnly) {
                String databaseUrl = config.getDatabaseUrl();
                if (databaseUrl.isBlank()) {
                    throw new IllegalStateException("DATABASE_URL is required in production.");
                }
                PostgresJsonStore.testConnection(databaseUrl);
                System.out.println("[CampusFind] PostgreSQL connectivity verified (credentials not displayed).");
            }

            if (migrateOnly) {
                String databaseUrl = config.getDatabaseUrl();
                if (databaseUrl.isBlank()) {
                    throw new IllegalStateException("DATABASE_URL is empty; migration stopped before reading local records.");
                }
                PostgresJsonStore.testConnection(databaseUrl);
                System.out.println("[CampusFind] Neon connectivity verified (credentials not displayed).");
            }

            Path dataDir = config.getDataDir();

            // 1. Repositories (thread-safe memory + atomic JSON persistence)
            FileUserRepository userRepo = new FileUserRepository(dataDir.resolve("users.json"));
            FileItemRepository itemRepo = new FileItemRepository(dataDir.resolve("items.json"));
            FileClaimRepository claimRepo = new FileClaimRepository(dataDir.resolve("claims.json"));
            FileNotificationRepository notifRepo = new FileNotificationRepository(dataDir.resolve("notifications.json"));
            FileAbuseReportRepository abuseRepo = new FileAbuseReportRepository(dataDir.resolve("abuse_reports.json"));

            if (migrateOnly) {
                verifyDataMigration(config);
                return;
            }

            // 2. Seed demo items ONLY in dev mode when empty
            if (config.shouldSeedDemoData()) {
                SeedDataLoader.seedIfEmpty(itemRepo, claimRepo);
            }

            // 3. Pluggable infrastructure adapters
            StorageService storageService = "cloudinary".equals(config.getStorageProvider())
                    ? new CloudinaryStorageService(config)
                    : new LocalStorageService(config.getUploadsDir());
            EmailService emailService = "brevo".equals(config.getEmailProvider()) || "https".equals(config.getEmailProvider()) || "resend".equals(config.getEmailProvider())
                    ? new HttpsEmailService(config)
                    : new DevEmailService();

            // 4. Core business services
            NotificationService notificationService = new NotificationService(notifRepo, userRepo, emailService, config.getPublicBaseUrl());
            MatchingService matchingService = new MatchingService(itemRepo);
            AuthService authService = new AuthService(config, userRepo, storageService, emailService, notificationService);
            ItemService itemService = new ItemService(itemRepo, storageService, matchingService, notificationService);
            ClaimService claimService = new ClaimService(claimRepo, itemRepo, itemService, storageService, notificationService, authService);
            AbuseReportService abuseService = new AbuseReportService(abuseRepo, itemService);

            // 5. Embedded Core Java HTTP Server
            CampusFindServer server = new CampusFindServer(
                    config, authService, itemService, claimService, matchingService,
                    notificationService, abuseService, storageService
            );
            server.start();

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nShutting down CampusFind server...");
                server.stop();
            }));

        } catch (Exception e) {
            System.err.println("Failed to start CampusFind: " + e.getMessage());
            if (!migrateOnly) e.printStackTrace();
            System.exit(1);
        }
    }

    private static void verifyDataMigration(AppConfig config) throws Exception {
        String databaseUrl = config.getDatabaseUrl();
        if (databaseUrl.isBlank()) {
            throw new IllegalStateException("Set DATABASE_URL before migrating local records.");
        }
        for (String key : new String[]{"users", "items", "claims", "notifications", "abuse_reports"}) {
            String migrated = PostgresJsonStore.read(databaseUrl, key);
            if (migrated == null) {
                Path localFile = config.getDataDir().resolve(key + ".json");
                if (Files.exists(localFile) && !Files.readString(localFile).isBlank()) {
                    throw new IllegalStateException("Local " + key + ".json was not migrated to Neon.");
                }
                PostgresJsonStore.writeIfAbsent(databaseUrl, key, "[]");
                migrated = PostgresJsonStore.read(databaseUrl, key);
                if (migrated == null) {
                    throw new IllegalStateException("Could not verify the " + key + " collection in Neon.");
                }
            }
            int recordCount = SimpleJson.parseArray(migrated).size();
            System.out.println("[CampusFind] Verified " + recordCount + " " + key + " records in Neon.");
        }
        migrateLegacyPrivateImages(config.getUploadsDir(), databaseUrl);
    }

    private static void migrateLegacyPrivateImages(Path uploadsDir, String databaseUrl) throws Exception {
        Path legacyRoot = uploadsDir.toAbsolutePath().normalize();
        Path privateDir = legacyRoot.resolve("private");
        int migrated = 0;
        for (Path directory : new Path[]{legacyRoot, privateDir}) {
            if (!Files.isDirectory(directory)) continue;
            try (Stream<Path> paths = Files.list(directory)) {
                for (Path path : paths.filter(Files::isRegularFile).toList()) {
                    String extension = path.getFileName().toString().toLowerCase();
                    int dot = extension.lastIndexOf('.');
                    extension = dot >= 0 ? extension.substring(dot + 1) : "";
                    if (!Set.of("jpg", "jpeg", "png", "webp", "gif").contains(extension)) continue;
                    long size = Files.size(path);
                    if (size == 0 || size > 5L * 1024L * 1024L) {
                        throw new IllegalStateException("Private image has an invalid size: " + path.getFileName());
                    }
                    String key = directory.equals(privateDir)
                            ? "/api/files/private/" + path.getFileName()
                            : "/uploads/" + path.getFileName();
                    byte[] imageBytes = Files.readAllBytes(path);
                    PostgresJsonStore.writePrivateImage(
                            databaseUrl,
                            key,
                            imageContentType(extension),
                            imageBytes
                    );
                    if (!Arrays.equals(imageBytes, PostgresJsonStore.readPrivateImage(databaseUrl, key))) {
                        throw new IllegalStateException("Private image verification failed: " + path.getFileName());
                    }
                    migrated++;
                }
            }
        }
        System.out.println("[CampusFind] Migrated " + migrated + " local private images to Neon.");
    }

    private static String imageContentType(String extension) {
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            default -> "image/jpeg";
        };
    }
}
