package com.campusfind.service;

import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.UnauthorizedException;
import com.campusfind.model.Notification;
import com.campusfind.model.User;
import com.campusfind.repository.FileNotificationRepository;

import com.campusfind.repository.FileUserRepository;
import java.util.concurrent.*;
import java.time.Instant;
import java.util.List;

/**
 * Manages in-app notifications for students and admins.
 */
public class NotificationService {
    private final FileNotificationRepository notificationRepo;

    private final FileUserRepository users;
    private final EmailService mail;
    private final String site;
    // Keep transactional alerts off the request and OTP paths. Bound the backlog during outages.
    private final ThreadPoolExecutor alerts = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256), Thread.ofPlatform().daemon().name("campusfind-alerts").factory());

    public NotificationService(FileNotificationRepository repository) {
        this(repository, null, null, "");
    }

    public NotificationService(FileNotificationRepository repository, FileUserRepository users,
                               EmailService mail, String site) {
        this.notificationRepo = repository;
        this.users = users;
        this.mail = mail;
        this.site = site;
    }

    public void notifyDecision(String userId, String title, String message) {
        notifyUser(userId, "VERIFICATION", title, message, "");
        email(userId, title, message + "\n\nSign in and open My activity to view your student status.");
    }

    private void email(String userId, String title, String body) {
        if (mail == null || users == null || userId == null || userId.isBlank()) return;
        try {
            alerts.execute(() -> {
                try {
                    if (!mail.isLiveEmailEnabled()) return;
                    User user = users.findById(userId).orElse(null);
                    if (user == null || !user.isEmailVerified() || user.getEmail() == null || user.getEmail().isBlank()) return;
                    mail.sendNotificationEmail(user.getEmail(), "CampusFind | " + title,
                            body + "\n\n" + site + "\n\nNever share your OTP or password with anyone.");
                } catch (RuntimeException unavailable) {
                    System.err.println("[CampusFind] Alert email failed. In-app notification retained.");
                }
            });
        } catch (RejectedExecutionException full) {
            System.err.println("[CampusFind] Email backlog full. In-app notification retained.");
        }
    }

    public Notification notifyUser(String userId, String type, String title, String message, String linkItemId) {
        if (userId == null || userId.isBlank()) return null;
        Notification n = new Notification();
        n.setId(notificationRepo.nextId());
        n.setUserId(userId);
        n.setType(type != null ? type : "INFO");
        n.setTitle(title);
        n.setMessage(message);
        n.setLinkItemId(linkItemId != null ? linkItemId : "");
        n.setRead(false);
        n.setCreatedAt(Instant.now().toString());
        Notification saved = notificationRepo.save(n);
        if ("MATCH".equals(type)) {
            // Do not copy user-entered titles, private clues or the other reporter's details into email.
            email(userId, title, "A strong match was found for your report " + linkItemId
                    + ". Sign in and open Matches to compare the reports. Confirm ownership before handover.");
        }
        return saved;
    }

    public List<Notification> getForUser(String userId) {
        return notificationRepo.findByUserId(userId);
    }

    public long countUnread(String userId) {
        return notificationRepo.findByUserId(userId).stream()
                .filter(n -> !n.isRead())
                .count();
    }

    public Notification markRead(String notificationId, User user) {
        Notification n = notificationRepo.findById(notificationId)
                .orElseThrow(() -> new ItemNotFoundException("Notification not found: " + notificationId));
        if (!user.getId().equals(n.getUserId()) && !user.isAdmin()) {
            throw new UnauthorizedException("Cannot modify another student's notification.");
        }
        n.setRead(true);
        return notificationRepo.save(n);
    }

    public int markAllRead(String userId) {
        int updated = 0;
        for (Notification n : notificationRepo.findByUserId(userId)) {
            if (!n.isRead()) {
                n.setRead(true);
                notificationRepo.save(n);
                updated++;
            }
        }
        return updated;
    }
}
