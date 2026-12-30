package com.campusfind.model;

/**
 * Categories of items commonly lost or found on a college campus.
 *
 * Core Java concept: Enum with fields and methods (encapsulation inside enums).
 */
public enum ItemCategory {
    ELECTRONICS("Electronics"),
    BOOKS("Books & Notes"),
    ID_CARDS("ID Cards & Documents"),
    KEYS("Keys"),
    BOTTLES_BAGS("Bottles & Bags"),
    STATIONERY("Stationery & Calculators"),
    CLOTHING("Clothing & Jackets"),
    ACCESSORIES("Accessories & Eyewear"),
    OTHER("Other");

    private final String displayName;

    ItemCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Safely parses a category name from API input (case-insensitive).
     */
    public static ItemCategory fromString(String value) {
        if (value == null || value.isBlank()) {
            return OTHER;
        }
        String normalized = value.trim().toUpperCase().replace(" ", "_").replace("-", "_");
        for (ItemCategory category : values()) {
            if (category.name().equals(normalized) || category.displayName.equalsIgnoreCase(value.trim())) {
                return category;
            }
        }
        return OTHER;
    }
}
