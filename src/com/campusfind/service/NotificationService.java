package com.campusfind.service;

import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.UnauthorizedException;
import com.campusfind.model.Notification;
import com.campusfind.model.User;
import com.campusfind.repository.FileNotificationRepository;

import java.time.Instant;
import java.util.List;

/**
 * Manages in-app notifications for students and admins.
 */
public class NotificationService {
    private final FileNotificationRepository notificationRepo;

    public NotificationService(FileNotificationRepository notificationRepo) {
        this.notificationRepo = notificationRepo;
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
        return notificationRepo.save(n);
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
