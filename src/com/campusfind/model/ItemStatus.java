package com.campusfind.model;

/**
 * Lifecycle status of a lost or found item.
 *
 * OPEN          -> Listed and active (accepting matches or claims)
 * CLAIM_PENDING -> Someone submitted ownership proof; awaiting verification
 * RETURNED      -> Handed back to the rightful owner (case closed)
 */
public enum ItemStatus {
    OPEN("Open"),
    CLAIM_PENDING("Claim Pending"),
    RETURNED("Returned");

    private final String label;

    ItemStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static ItemStatus fromString(String value) {
        if (value == null || value.isBlank()) {
            return OPEN;
        }
        for (ItemStatus status : values()) {
            if (status.name().equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        return OPEN;
    }
}
