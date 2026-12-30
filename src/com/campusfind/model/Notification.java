package com.campusfind.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents a user-facing notification (claim submitted, more evidence requested,
 * handover code issued, item matched, abuse report resolved, etc.).
 */
public class Notification {
    private String id;
    private String userId;
    private String title;
    private String message;
    private String linkItemId;
    private String type; // INFO, CLAIM, HANDOVER, MATCH, VERIFICATION
    private boolean read;
    private String createdAt;

    public Notification() {
        this.type = "INFO";
        this.read = false;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("userId", userId);
        map.put("title", title != null ? title : "");
        map.put("message", message != null ? message : "");
        map.put("linkItemId", linkItemId != null ? linkItemId : "");
        map.put("type", type != null ? type : "INFO");
        map.put("read", read);
        map.put("createdAt", createdAt != null ? createdAt : "");
        return map;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getLinkItemId() { return linkItemId; }
    public void setLinkItemId(String linkItemId) { this.linkItemId = linkItemId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public boolean isRead() { return read; }
    public void setRead(boolean read) { this.read = read; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
