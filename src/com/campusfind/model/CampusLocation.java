package com.campusfind.model;

/**
 * Standard college campus locations so students can filter items consistently.
 */
public enum CampusLocation {
    LIBRARY("Central Library"),
    CANTEEN("Canteen / Cafeteria"),
    MAIN_GATE("Main Gate"),
    AUDITORIUM("Auditorium"),
    LAB_BLOCK("Computer Lab Block"),
    CLASSROOM_BLOCK("Classroom Block"),
    HOSTEL("Hostel Area"),
    SPORTS_GROUND("Sports Ground"),
    PARKING("Parking Area"),
    OTHER("Other Campus Area");

    private final String displayName;

    CampusLocation(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static CampusLocation fromString(String value) {
        if (value == null || value.isBlank()) {
            return OTHER;
        }
        String normalized = value.trim().toUpperCase().replace(" ", "_").replace("-", "_");
        for (CampusLocation loc : values()) {
            if (loc.name().equals(normalized) || loc.displayName.equalsIgnoreCase(value.trim())) {
                return loc;
            }
        }
        return OTHER;
    }
}
