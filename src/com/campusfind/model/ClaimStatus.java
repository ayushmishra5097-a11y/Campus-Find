package com.campusfind.model;

/**
 * Lifecycle status of an ownership proof claim.
 *
 * PENDING             -> Awaiting finder / admin review
 * MORE_INFO_REQUESTED -> Reviewer asked the claimant for additional evidence
 * AWAITING_HANDOVER   -> Proof approved; waiting for 6-digit handover confirmation code
 * APPROVED            -> Handover confirmed; item is marked RETURNED
 * REJECTED            -> Proof rejected
 */
public enum ClaimStatus {
    PENDING("Pending Review"),
    MORE_INFO_REQUESTED("More Evidence Requested"),
    AWAITING_HANDOVER("Approved — Awaiting Handover"),
    APPROVED("Returned & Confirmed"),
    REJECTED("Rejected");

    private final String label;

    ClaimStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isActive() {
        return this == PENDING || this == MORE_INFO_REQUESTED || this == AWAITING_HANDOVER;
    }

    public static ClaimStatus fromString(String value) {
        if (value == null || value.isBlank()) {
            return PENDING;
        }
        for (ClaimStatus status : values()) {
            if (status.name().equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        return PENDING;
    }
}
