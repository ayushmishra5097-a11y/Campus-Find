package com.campusfind.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tracks student reports of suspicious, fake, spam, or abusive listings.
 */
public class AbuseReport {
    private String id;
    private String itemId;
    private String itemTitle;
    private String reporterUserId;
    private String reporterName;
    private String reason;
    private String details;
    private String status; // OPEN, REVIEWED, DISMISSED
    private String createdAt;

    public AbuseReport() {
        this.status = "OPEN";
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("itemId", itemId != null ? itemId : "");
        map.put("itemTitle", itemTitle != null ? itemTitle : "");
        map.put("reporterUserId", reporterUserId != null ? reporterUserId : "");
        map.put("reporterName", reporterName != null ? reporterName : "");
        map.put("reason", reason != null ? reason : "");
        map.put("details", details != null ? details : "");
        map.put("status", status != null ? status : "OPEN");
        map.put("createdAt", createdAt != null ? createdAt : "");
        return map;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }
    public String getItemTitle() { return itemTitle; }
    public void setItemTitle(String itemTitle) { this.itemTitle = itemTitle; }
    public String getReporterUserId() { return reporterUserId; }
    public void setReporterUserId(String reporterUserId) { this.reporterUserId = reporterUserId; }
    public String getReporterName() { return reporterName; }
    public void setReporterName(String reporterName) { this.reporterName = reporterName; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
