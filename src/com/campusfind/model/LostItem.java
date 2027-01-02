package com.campusfind.model;

import java.util.Map;

/**
 * Concrete subclass representing an item that a student LOST on campus.
 *
 * Core Java concept: Inheritance (`extends Item`) and Method Overriding (`@Override`).
 * Includes an optional reward or urgency note.
 */
public class LostItem extends Item {
    private String rewardNote;
    // Optional for historical records. One handover may resolve two reports.
    private String recoveredVia = "";

    public String getRecoveredVia() { return recoveredVia; }
    public void setRecoveredVia(String id) { recoveredVia = id == null ? "" : id; }

    public LostItem() {
        super();
    }

    @Override
    public String getItemType() {
        return "LOST";
    }

    @Override
    public String getDateLabel() {
        return "Lost on";
    }

    public String getRewardNote() {
        return rewardNote;
    }

    public void setRewardNote(String rewardNote) {
        this.rewardNote = rewardNote;
    }

    @Override
    public Map<String, Object> toPublicMap(boolean includePrivateContact) {
        // Security fix (Audit S3): Do NOT expose reporter email/phone to everyone!
        // Contact stays hidden unless authorized (owner, admin, or returned/handover).
        Map<String, Object> map = super.toPublicMap(includePrivateContact);
        map.put("rewardNote", rewardNote != null ? rewardNote : "");
        if (includePrivateContact) map.put("recoveredVia", recoveredVia);
        map.put("verificationQuestion", "");
        return map;
    }

    @Override
    public Map<String, Object> toStorageMap() {
        Map<String, Object> map = super.toStorageMap();
        map.put("rewardNote", rewardNote != null ? rewardNote : "");
        return map;
    }
}
