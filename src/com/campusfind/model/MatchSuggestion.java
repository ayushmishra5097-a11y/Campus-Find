package com.campusfind.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents a smart match suggestion linking a LostItem with a potential FoundItem.
 */
public class MatchSuggestion {
    private final String lostItemId;
    private final String lostTitle;
    private final String foundItemId;
    private final String foundTitle;
    private final int score;              // 0 to 100
    private final List<String> reasons;   // Human-readable explanation of why they matched

    public MatchSuggestion(String lostItemId, String lostTitle,
                           String foundItemId, String foundTitle,
                           int score, List<String> reasons) {
        this.lostItemId = lostItemId;
        this.lostTitle = lostTitle;
        this.foundItemId = foundItemId;
        this.foundTitle = foundTitle;
        this.score = score;
        this.reasons = reasons != null ? reasons : new ArrayList<>();
    }

    public int getScore() {
        return score;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lostItemId", lostItemId);
        map.put("lostTitle", lostTitle);
        map.put("foundItemId", foundItemId);
        map.put("foundTitle", foundTitle);
        map.put("score", score);
        map.put("reasons", reasons);
        return map;
    }
}
