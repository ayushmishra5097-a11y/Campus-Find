package com.campusfind.model;

import java.util.Map;

/**
 * Concrete subclass representing an item that a student FOUND on campus.
 *
 * Core Java concept: Inheritance (`extends Item`) + Polymorphism (`@Override`).
 * Adds a `verificationQuestion` so only the real owner can prove ownership
 * and claim the item. Also tracks where the item is currently kept for pickup.
 */
public class FoundItem extends Item {
    private String verificationQuestion;  // e.g., "What sticker is on the back?"
    private String pickupLocation;        // e.g., "Campus Security Desk / Finder"

    public FoundItem() {
        super();
    }

    @Override
    public String getItemType() {
        return "FOUND";
    }

    @Override
    public String getDateLabel() {
        return "Found on";
    }

    public String getVerificationQuestion() {
        return verificationQuestion;
    }

    public void setVerificationQuestion(String verificationQuestion) {
        this.verificationQuestion = verificationQuestion;
    }

    public String getPickupLocation() {
        return pickupLocation;
    }

    public void setPickupLocation(String pickupLocation) {
        this.pickupLocation = pickupLocation;
    }

    @Override
    public Map<String, Object> toPublicMap(boolean includePrivateContact) {
        // Hide finder phone/email until claim approval unless caller is authorized.
        boolean showContact = includePrivateContact || getStatus() == ItemStatus.RETURNED;
        Map<String, Object> map = super.toPublicMap(showContact);
        map.put("verificationQuestion", verificationQuestion != null ? verificationQuestion : "");
        map.put("pickupLocation", pickupLocation != null ? pickupLocation : "");
        map.put("rewardNote", "");
        return map;
    }

    @Override
    public Map<String, Object> toStorageMap() {
        Map<String, Object> map = super.toStorageMap();
        map.put("verificationQuestion", verificationQuestion != null ? verificationQuestion : "");
        map.put("pickupLocation", pickupLocation != null ? pickupLocation : "");
        return map;
    }
}
