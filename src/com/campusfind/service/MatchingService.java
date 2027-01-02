package com.campusfind.service;

import com.campusfind.model.Item;
import com.campusfind.model.CampusLocation;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.MatchSuggestion;
import com.campusfind.repository.FileItemRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;

/**
 * Smart Lost <-> Found matching engine written in pure Core Java.
 *
 * Scoring breakdown (max 100 points):
 *  - Same category:           +35 points
 *  - Same campus location:    +25 points
 *  - Shared meaningful words: up to +40 points (title & description keywords)
 *
 * Core Java concepts: HashSet intersection, Regex tokenization, Streams, Comparator.
 */
public class MatchingService {
    private static final Set<String> GENERIC_WORDS = Set.of(
            "the", "and", "for", "with", "near", "from", "was", "were", "have", "has",
            "that", "this", "lost", "found", "item", "college", "campus", "please", "very",
            "inside", "outside", "left", "forgot", "missing", "help", "return", "contact",
            "room", "area", "block", "floor", "around", "about", "there", "here"
    );

    private final FileItemRepository itemRepo;

    public MatchingService(FileItemRepository itemRepo) {
        this.itemRepo = itemRepo;
    }

    public List<MatchSuggestion> findTopMatches(int minScore) {
        List<Item> all = itemRepo.findAll();
        List<Item> lostItems = all.stream()
                .filter(i -> "LOST".equals(i.getItemType()) && i.getStatus() != ItemStatus.RETURNED)
                .toList();
        List<Item> foundItems = all.stream()
                .filter(i -> "FOUND".equals(i.getItemType()) && i.getStatus() != ItemStatus.RETURNED)
                .toList();

        // Request-scoped so edits are reflected immediately, even after a photo or title change.
        Map<String, Set<String>> terms = new HashMap<>();
        for (Item item : all) {
            if (item.getStatus() != ItemStatus.RETURNED) terms.put(item.getId(), keywords(item));
        }
        List<MatchSuggestion> suggestions = new ArrayList<>();
        for (Item lost : lostItems) {
            for (Item found : foundItems) {
                MatchSuggestion match = scorePair(lost, found, terms.get(lost.getId()), terms.get(found.getId()));
                if (match.getScore() >= minScore) {
                    suggestions.add(match);
                }
            }
        }
        suggestions.sort(Comparator.comparingInt(MatchSuggestion::getScore).reversed());
        return suggestions;
    }

    public List<MatchSuggestion> findMatchesForItem(Item target) {
        if (target.getStatus() == ItemStatus.RETURNED) return List.of();
        Set<String> targetTerms = keywords(target);
        boolean targetIsLost = "LOST".equals(target.getItemType());
        return itemRepo.findAll().stream()
                .filter(other -> other.getStatus() != ItemStatus.RETURNED)
                .filter(other -> targetIsLost ? "FOUND".equals(other.getItemType()) : "LOST".equals(other.getItemType()))
                .map(other -> targetIsLost ? scorePair(target, other, targetTerms, keywords(other))
                        : scorePair(other, target, keywords(other), targetTerms))
                .filter(m -> m.getScore() > 35)
                .sorted(Comparator.comparingInt(MatchSuggestion::getScore).reversed())
                .limit(5)
                .toList();
    }

    private Set<String> keywords(Item item) {
        return tokenize(item.getTitle() + " " + item.getDescription() + " " + item.getLocationDetail());
    }

    private MatchSuggestion scorePair(Item lost, Item found, Set<String> lostTokens, Set<String> foundTokens) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        if (lost.getCategory() == found.getCategory()) {
            score += 35;
            reasons.add("Same category (" + lost.getCategory().getDisplayName() + ")");
        }

        if (lost.getLocation() != CampusLocation.OTHER && lost.getLocation() == found.getLocation()) {
            score += 25;
            reasons.add("Same area (" + lost.getLocation().getDisplayName() + ")");
        }

        // Set intersection using retainAll
        Set<String> shared = new HashSet<>(lostTokens);
        shared.retainAll(foundTokens);

        if (!shared.isEmpty()) {
            int keywordPoints = Math.min(40, shared.size() * 12);
            score += keywordPoints;
            List<String> sampleWords = shared.stream().sorted().limit(4).toList();
            reasons.add("Matching keywords: " + String.join(", ", sampleWords));
        }

        return new MatchSuggestion(
                lost.getId(), lost.getTitle(),
                found.getId(), found.getTitle(),
                Math.min(100, score),
                reasons
        );
    }

    private Set<String> tokenize(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) return tokens;
        String[] parts = text.toLowerCase().split("[^a-z0-9]+");
        for (String part : parts) {
            if (part.length() >= 3 && !GENERIC_WORDS.contains(part)) {
                tokens.add(part);
            }
        }
        return tokens;
    }
}
