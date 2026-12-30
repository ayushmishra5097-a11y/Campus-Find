package com.campusfind.model;

/**
 * Separate from email ownership verification: tracks whether college student
 * identity credentials have been verified (auto for institutional email or approved by Admin).
 */
public enum IdentityStatus {
    PENDING_REVIEW("Pending Verification"),
    VERIFIED("Verified Student"),
    REJECTED("Verification Rejected");

    private final String label;

    IdentityStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static IdentityStatus fromString(String value) {
        if (value == null || value.isBlank()) {
            return VERIFIED; // backward compatibility for existing accounts in data/users.json
        }
        for (IdentityStatus s : values()) {
            if (s.name().equalsIgnoreCase(value.trim())) {
                return s;
            }
        }
        return PENDING_REVIEW;
    }
}
