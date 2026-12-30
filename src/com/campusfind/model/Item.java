package com.campusfind.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Abstract base class representing ANY reported item in CampusFind.
 *
 * Core Java concepts demonstrated:
 *  1. Abstraction  - Cannot instantiate `new Item(...)` directly; must use LostItem or FoundItem.
 *  2. Encapsulation - All fields are private and exposed via getters/setters.
 *  3. Inheritance   - Common attributes and serialization logic live here once.
 *  4. Polymorphism  - Subclasses override getItemType(), getDateLabel(), and toMap().
 */
public abstract class Item {
    private String id;
    private String title;
    private ItemCategory category;
    private CampusLocation location;
    private String locationDetail;   // e.g., "2nd Floor, Reading Table 4"
    private String eventDate;        // ISO date yyyy-MM-dd (date lost or date found)
    private String description;
    private String brand;            // Optional
    private String color;            // Optional
    private String privateDetails;   // Optional hidden identifying details (NEVER shown publicly!)
    private String imagePath;        // e.g., "/media/items/abc.jpg" or "/uploads/abc.jpg"
    private ItemStatus status;

    // Reporter contact details (populated from verified logged-in student!)
    private String ownerUserId;
    private String reporterName;
    private String reporterRollNo;
    private String reporterDepartment;
    private String reporterEmail;
    private String reporterPhone;

    // Hashed secret passkey (SHA-256 + salt) so only reporter or admin can manage claims
    private String passkeyHash;
    private String passkeySalt;

    // Audit timestamp
    private String createdAt;

    protected Item() {
        this.status = ItemStatus.OPEN;
        this.category = ItemCategory.OTHER;
        this.location = CampusLocation.OTHER;
    }

    // --- Abstract polymorphic methods implemented by subclasses ---
    public abstract String getItemType();     // "LOST" or "FOUND"
    public abstract String getDateLabel();    // "Lost on" or "Found on"

    /**
     * Polymorphic display summary used in logs, matching, and API responses.
     */
    public String getSummaryLine() {
        return "[" + getItemType() + "] " + title + " (" + category.getDisplayName()
                + " @ " + location.getDisplayName() + ")";
    }

    /**
     * Converts this Item into a Map ready for JSON serialization.
     * Notice `includePrivateContact`: found-item contact stays hidden until claim approval!
     */
    public Map<String, Object> toPublicMap(boolean includePrivateContact) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("type", getItemType());
        map.put("dateLabel", getDateLabel());
        map.put("title", title);
        map.put("category", category.name());
        map.put("categoryLabel", category.getDisplayName());
        map.put("location", location.name());
        map.put("locationLabel", location.getDisplayName());
        map.put("locationDetail", locationDetail != null ? locationDetail : "");
        map.put("eventDate", eventDate != null ? eventDate : "");
        map.put("description", description != null ? description : "");
        map.put("brand", brand != null ? brand : "");
        map.put("color", color != null ? color : "");
        map.put("imagePath", imagePath != null ? imagePath : "");
        map.put("status", status.name());
        map.put("statusLabel", status.getLabel());
        map.put("ownerUserId", ownerUserId != null ? ownerUserId : "");
        map.put("reporterName", reporterName != null ? reporterName : "");
        map.put("reporterRollNo", reporterRollNo != null ? reporterRollNo : "");
        map.put("reporterDepartment", reporterDepartment != null ? reporterDepartment : "");
        map.put("createdAt", createdAt != null ? createdAt : "");

        if (includePrivateContact) {
            map.put("privateDetails", privateDetails != null ? privateDetails : "");
            map.put("reporterEmail", reporterEmail != null ? reporterEmail : "");
            map.put("reporterPhone", reporterPhone != null ? reporterPhone : "");
        } else {
            map.put("privateDetails", "");
            map.put("reporterEmail", "");
            map.put("reporterPhone", "");
        }
        return map;
    }

    /**
     * Converts this Item into a full Map for persistent storage in data/items.json.
     */
    public Map<String, Object> toStorageMap() {
        Map<String, Object> map = toPublicMap(true);
        map.put("passkeyHash", passkeyHash != null ? passkeyHash : "");
        map.put("passkeySalt", passkeySalt != null ? passkeySalt : "");
        return map;
    }

    // --- Getters and Setters (Encapsulation) ---
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public ItemCategory getCategory() { return category; }
    public void setCategory(ItemCategory category) { this.category = category != null ? category : ItemCategory.OTHER; }

    public CampusLocation getLocation() { return location; }
    public void setLocation(CampusLocation location) { this.location = location != null ? location : CampusLocation.OTHER; }

    public String getLocationDetail() { return locationDetail; }
    public void setLocationDetail(String locationDetail) { this.locationDetail = locationDetail; }

    public String getEventDate() { return eventDate; }
    public void setEventDate(String eventDate) { this.eventDate = eventDate; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public String getPrivateDetails() { return privateDetails; }
    public void setPrivateDetails(String privateDetails) { this.privateDetails = privateDetails; }

    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }

    public ItemStatus getStatus() { return status; }
    public void setStatus(ItemStatus status) { this.status = status != null ? status : ItemStatus.OPEN; }

    public String getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(String ownerUserId) { this.ownerUserId = ownerUserId; }

    public String getReporterName() { return reporterName; }
    public void setReporterName(String reporterName) { this.reporterName = reporterName; }

    public String getReporterRollNo() { return reporterRollNo; }
    public void setReporterRollNo(String reporterRollNo) { this.reporterRollNo = reporterRollNo; }

    public String getReporterDepartment() { return reporterDepartment; }
    public void setReporterDepartment(String reporterDepartment) { this.reporterDepartment = reporterDepartment; }

    public String getReporterEmail() { return reporterEmail; }
    public void setReporterEmail(String reporterEmail) { this.reporterEmail = reporterEmail; }

    public String getReporterPhone() { return reporterPhone; }
    public void setReporterPhone(String reporterPhone) { this.reporterPhone = reporterPhone; }

    public String getPasskeyHash() { return passkeyHash; }
    public void setPasskeyHash(String passkeyHash) { this.passkeyHash = passkeyHash; }

    public String getPasskeySalt() { return passkeySalt; }
    public void setPasskeySalt(String passkeySalt) { this.passkeySalt = passkeySalt; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
