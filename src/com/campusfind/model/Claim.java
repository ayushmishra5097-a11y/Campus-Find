package com.campusfind.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Represents a student's ownership proof claim for a Found (or Lost) item.
 */
public class Claim {
    private String id;
    private String itemId;
    private String itemTitle;
    private String claimantUserId;
    private String claimantName;
    private String claimantRollNo;
    private String claimantDepartment;
    private String claimantEmail;
    private String claimantPhone;
    private String proofAnswer;         // Written proof / answer to verification question
    private String proofImagePath;      // Optional uploaded private proof image
    private String additionalEvidence;  // Submitted after MORE_INFO_REQUESTED
    private ClaimStatus status;
    private String reviewerNote;        // Reason when approved, rejected, or requesting info
    private String handoverCode;        // 6-digit code generated when proof is approved
    private String handoverConfirmedAt; // Timestamp when physical handover was confirmed
    private String createdAt;
    private String reviewedAt;

    public Claim() {
        this.status = ClaimStatus.PENDING;
    }

    public Map<String, Object> toPublicMap(boolean includeContact) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("itemId", itemId);
        map.put("itemTitle", itemTitle != null ? itemTitle : "");
        map.put("claimantUserId", claimantUserId != null ? claimantUserId : "");
        map.put("claimantName", claimantName != null ? claimantName : "");
        map.put("claimantRollNo", claimantRollNo != null ? claimantRollNo : "");
        map.put("claimantDepartment", claimantDepartment != null ? claimantDepartment : "");
        map.put("proofAnswer", includeContact ? (proofAnswer != null ? proofAnswer : "") : "(Visible to Finder/Admin for verification)");
        map.put("proofImagePath", includeContact ? (proofImagePath != null ? proofImagePath : "") : "");
        map.put("additionalEvidence", includeContact ? (additionalEvidence != null ? additionalEvidence : "") : "");
        map.put("status", status.name());
        map.put("statusLabel", status.getLabel());
        map.put("reviewerNote", reviewerNote != null ? reviewerNote : "");
        map.put("handoverConfirmedAt", handoverConfirmedAt != null ? handoverConfirmedAt : "");
        map.put("createdAt", createdAt != null ? createdAt : "");
        map.put("reviewedAt", reviewedAt != null ? reviewedAt : "");

        if (includeContact) {
            map.put("claimantEmail", claimantEmail != null ? claimantEmail : "");
            map.put("claimantPhone", claimantPhone != null ? claimantPhone : "");
            map.put("handoverCode", handoverCode != null ? handoverCode : "");
        } else {
            map.put("claimantEmail", "");
            map.put("claimantPhone", "");
            map.put("handoverCode", "");
        }
        return map;
    }

    public Map<String, Object> toStorageMap() {
        return toPublicMap(true);
    }

    // --- Getters and Setters ---
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getItemId() { return itemId; }
    public void setItemId(String itemId) { this.itemId = itemId; }

    public String getItemTitle() { return itemTitle; }
    public void setItemTitle(String itemTitle) { this.itemTitle = itemTitle; }

    public String getClaimantUserId() { return claimantUserId; }
    public void setClaimantUserId(String claimantUserId) { this.claimantUserId = claimantUserId; }

    public String getClaimantName() { return claimantName; }
    public void setClaimantName(String claimantName) { this.claimantName = claimantName; }

    public String getClaimantRollNo() { return claimantRollNo; }
    public void setClaimantRollNo(String claimantRollNo) { this.claimantRollNo = claimantRollNo; }

    public String getClaimantDepartment() { return claimantDepartment; }
    public void setClaimantDepartment(String claimantDepartment) { this.claimantDepartment = claimantDepartment; }

    public String getClaimantEmail() { return claimantEmail; }
    public void setClaimantEmail(String claimantEmail) { this.claimantEmail = claimantEmail; }

    public String getClaimantPhone() { return claimantPhone; }
    public void setClaimantPhone(String claimantPhone) { this.claimantPhone = claimantPhone; }

    public String getProofAnswer() { return proofAnswer; }
    public void setProofAnswer(String proofAnswer) { this.proofAnswer = proofAnswer; }

    public String getProofImagePath() { return proofImagePath; }
    public void setProofImagePath(String proofImagePath) { this.proofImagePath = proofImagePath; }

    public String getAdditionalEvidence() { return additionalEvidence; }
    public void setAdditionalEvidence(String additionalEvidence) { this.additionalEvidence = additionalEvidence; }

    public String getHandoverCode() { return handoverCode; }
    public void setHandoverCode(String handoverCode) { this.handoverCode = handoverCode; }

    public String getHandoverConfirmedAt() { return handoverConfirmedAt; }
    public void setHandoverConfirmedAt(String handoverConfirmedAt) { this.handoverConfirmedAt = handoverConfirmedAt; }

    public ClaimStatus getStatus() { return status; }
    public void setStatus(ClaimStatus status) { this.status = status != null ? status : ClaimStatus.PENDING; }

    public String getReviewerNote() { return reviewerNote; }
    public void setReviewerNote(String reviewerNote) { this.reviewerNote = reviewerNote; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public String getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(String reviewedAt) { this.reviewedAt = reviewedAt; }
}
