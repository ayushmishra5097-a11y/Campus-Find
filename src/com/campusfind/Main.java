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
import com.campusfind.service.DevEmailService;
import com.campusfind.service.EmailService;
import com.campusfind.service.HttpsEmailService;
import com.campusfind.service.ItemService;
import com.campusfind.service.LocalStorageService;
import com.campusfind.service.MatchingService;
import com.campusfind.service.NotificationService;
import com.campusfind.service.StorageService;
import com.campusfind.util.SeedDataLoader;

import java.nio.file.Path;

/**
 * Entry point for the CampusFind Core Java web application.
 * Uses manual Dependency Injection wired from `AppConfig`.
 */
public class Main {
    public static void main(String[] args) {
        AppConfig config = AppConfig.load();
        if (args.length > 0) {
            try {
                System.setProperty("PORT", args[0]);
            } catch (Exception ignored) {}
        }

        try {
            Path dataDir = config.getDataDir();

            // 1. Repositories (thread-safe memory + atomic JSON persistence)
            FileUserRepository userRepo = new FileUserRepository(dataDir.resolve("users.json"));
            FileItemRepository itemRepo = new FileItemRepository(dataDir.resolve("items.json"));
            FileClaimRepository claimRepo = new FileClaimRepository(dataDir.resolve("claims.json"));
            FileNotificationRepository notifRepo = new FileNotificationRepository(dataDir.resolve("notifications.json"));
            FileAbuseReportRepository abuseRepo = new FileAbuseReportRepository(dataDir.resolve("abuse_reports.json"));

            // 2. Seed demo items ONLY in dev mode when empty
            if (config.shouldSeedDemoData()) {
                SeedDataLoader.seedIfEmpty(itemRepo, claimRepo);
            }

            // 3. Pluggable infrastructure adapters
            StorageService storageService = new LocalStorageService(config.getUploadsDir());
            EmailService emailService = "https".equals(config.getEmailProvider()) || "resend".equals(config.getEmailProvider())
                    ? new HttpsEmailService(config)
                    : new DevEmailService();

            // 4. Core business services
            NotificationService notificationService = new NotificationService(notifRepo);
            MatchingService matchingService = new MatchingService(itemRepo);
            AuthService authService = new AuthService(config, userRepo, storageService, emailService, notificationService);
            ItemService itemService = new ItemService(itemRepo, storageService, matchingService, notificationService);
            ClaimService claimService = new ClaimService(claimRepo, itemRepo, itemService, storageService, notificationService);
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
            e.printStackTrace();
            System.exit(1);
        }
    }
}
