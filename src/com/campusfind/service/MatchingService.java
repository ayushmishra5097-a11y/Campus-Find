package com.campusfind.service;

import com.campusfind.model.*;
import com.campusfind.repository.FileItemRepository;
import java.util.*;

/** Rank comparable reports. A score is a similarity measure, not proof of ownership. */
public class MatchingService {
    public static final int MIN_SCORE = 70;
    private static final Set<String> COLORS = Set.of("black","white","red","green","blue","grey",
            "yellow","pink","purple","silver","gold","orange","brown","beige","teal","navy","violet");
    private static final Set<String> COMMON = Set.of("the","and","for","with","near","from","was","were",
            "have","has","that","this","lost","found","item","college","campus","please","very","inside",
            "outside","left","forgot","missing","help","return","contact","room","area","block","floor",
            "around","about","there","here","library","desk","table","canteen","hall","gate","lab","class",
            "under","behind","front","next","today","yesterday","color","colour","small","large","new","old",
            "electronics","accessories","wireless","bluetooth","water","scientific","stainless","steel","dark","light");
    // Accessories take precedence so a laptop charger cannot match a laptop.
    private static final List<String> TYPES = List.of("charger","adapter","cable","case","mouse","keyboard",
            "earbuds","headphones","speaker","watch","calculator","bottle","bag","wallet","key","card",
            "pass","glasses","phone","laptop","tablet","camera","notebook","book","pen","pencil","umbrella",
            "jacket","shirt","shoe","ring","bracelet","helmet","pendrive","powerbank","document");
    private static final Map<String,String> ALIASES = Map.ofEntries(
            Map.entry("gray","grey"), Map.entry("mobile","phone"), Map.entry("smartphone","phone"),
            Map.entry("iphone","phone"), Map.entry("macbook","laptop"), Map.entry("backpack","bag"),
            Map.entry("rucksack","bag"), Map.entry("keys","key"), Map.entry("earphones","earbuds"),
            Map.entry("earbud","earbuds"), Map.entry("airpods","earbuds"), Map.entry("airdopes","earbuds"),
            Map.entry("earpods","earbuds"), Map.entry("headset","headphones"), Map.entry("flask","bottle"),
            Map.entry("purse","wallet"), Map.entry("idcard","card"), Map.entry("cover","case"),
            Map.entry("shoes","shoe"), Map.entry("specs","glasses"), Map.entry("ipad","tablet"));

    private final FileItemRepository itemRepo;
    public MatchingService(FileItemRepository itemRepo) { this.itemRepo = itemRepo; }

    private record Features(Item item, String kind, Set<String> colors, Set<String> details, Set<String> models) {}
    private record Pair(Features lost, Features found, MatchSuggestion suggestion) {}

    private static Set<String> words(String text) {
        Set<String> result = new TreeSet<>();
        if (text == null) return result;
        String normalized = text.toLowerCase(Locale.ROOT).replace("power bank","powerbank")
                .replace("ear buds","earbuds").replace("pen drive","pendrive").replace("id card","idcard");
        for (String raw : normalized.split("[^\\p{L}\\p{M}\\p{N}]+")) {
            if (raw.length() < 3 && !raw.equals("hp") && !raw.equals("lg")) continue;
            if (!COMMON.contains(raw)) result.add(ALIASES.getOrDefault(raw,raw));
        }
        return result;
    }

    private static Features features(Item item) {
        Set<String> title = words(item.getTitle());
        Set<String> details = new TreeSet<>(title);
        details.addAll(words(item.getDescription()));
        details.addAll(words(item.getBrand()));
        details.addAll(words(item.getColor()));
        Set<String> colors = new TreeSet<>(details);
        colors.retainAll(COLORS);
        title.removeAll(COLORS);
        String kind = TYPES.stream().filter(title::contains).findFirst().orElse(String.join(" ", title));
        details.removeAll(COLORS);
        details.removeAll(TYPES);
        if (!TYPES.contains(kind)) details.removeAll(title);
        Set<String> models = new TreeSet<>();
        for (String word : details) {
            if (word.matches("(?=.*[a-z])(?=.*[0-9])[a-z0-9]{3,}")) models.add(word);
        }
        return new Features(item, kind, colors, details, models);
    }

    private static Pair score(Features a, Features b) {
        Item lost = a.item(), found = b.item();
        if (lost.getOwnerUserId() != null && !lost.getOwnerUserId().isBlank()
                && lost.getOwnerUserId().equals(found.getOwnerUserId())) return null;
        if (!a.models().isEmpty() && !b.models().isEmpty() && Collections.disjoint(a.models(), b.models())) return null;
        boolean color = !Collections.disjoint(a.colors(), b.colors());
        if (!color && !a.colors().isEmpty() && !b.colors().isEmpty()) return null;
        List<String> reasons = new ArrayList<>();
        reasons.add("Item type · " + a.kind());
        int points = 40;
        if (lost.getCategory() != ItemCategory.OTHER && lost.getCategory() == found.getCategory()) {
            points += 15;
            reasons.add("Category · " + lost.getCategory().getDisplayName());
        }
        if (lost.getLocation() != CampusLocation.OTHER && lost.getLocation() == found.getLocation()) {
            points += 15;
            reasons.add("Location · " + lost.getLocation().getDisplayName());
        }
        if (color) {
            points += 15;
            reasons.add("Matching colour");
        }
        Set<String> shared = new TreeSet<>(a.details());
        shared.retainAll(b.details());
        if (!shared.isEmpty()) {
            points += 15;
            reasons.add("Shared details · " + String.join(", ", shared.stream().limit(3).toList()));
        }
        if (reasons.size() < 3 || points < MIN_SCORE) return null;
        return new Pair(a,b,new MatchSuggestion(lost.getId(),lost.getTitle(),found.getId(),found.getTitle(),points,reasons));
    }

    private static final Comparator<Pair> BEST = Comparator
            .comparingInt((Pair p) -> p.suggestion().getScore()).reversed()
            .thenComparing(p -> p.lost().item().getId()).thenComparing(p -> p.found().item().getId());

    // Keep only reciprocal first choices. A report never appears in two pairs.
    // When looking up one report, only its own type needs to be compared.
    private List<Pair> pairs(Item target) {
        if (target != null && target.getStatus() == ItemStatus.RETURNED) return List.of();
        String kind = target == null ? null : features(target).kind();
        Map<String,List<Features>> found = new HashMap<>();
        List<Features> lost = new ArrayList<>();
        for (Item item : itemRepo.findAll()) {
            if (item.getStatus() == ItemStatus.RETURNED) continue;
            Features f = features(item);
            if (f.kind().isEmpty() || (kind != null && !kind.equals(f.kind()))) continue;
            if ("LOST".equals(item.getItemType())) lost.add(f);
            else if ("FOUND".equals(item.getItemType())) found.computeIfAbsent(f.kind(), k -> new ArrayList<>()).add(f);
        }
        Map<String,Pair> bestLost = new HashMap<>(), bestFound = new HashMap<>();
        for (Features a : lost) {
            for (Features b : found.getOrDefault(a.kind(),List.of())) {
                Pair p = score(a,b);
                if (p == null) continue;
                bestLost.merge(a.item().getId(),p,java.util.function.BinaryOperator.minBy(BEST));
                bestFound.merge(b.item().getId(),p,java.util.function.BinaryOperator.minBy(BEST));
            }
        }
        return bestLost.values().stream()
                .filter(p -> bestFound.get(p.found().item().getId()) == p)
                .filter(p -> target == null || target.getId().equals(p.lost().item().getId())
                        || target.getId().equals(p.found().item().getId()))
                .sorted(BEST).toList();
    }

    public List<MatchSuggestion> findTopMatches(int minScore) {
        return pairs(null).stream().map(Pair::suggestion).filter(m -> m.getScore() >= minScore).toList();
    }

    public List<MatchSuggestion> findMatchesForItem(Item target) {
        return pairs(target).stream().map(Pair::suggestion).toList();
    }

    String partnerId(Item target) {
        return pairs(target).stream().map(p -> target.getId().equals(p.lost().item().getId())
                ? p.found().item().getId() : p.lost().item().getId()).findFirst().orElse(null);
    }

    public void notifyMatch(Item saved, NotificationService notifications) {
        for (Pair p : pairs(saved)) {
            for (Item report : List.of(p.lost().item(),p.found().item())) {
                notifications.notifyUser(report.getOwnerUserId(), "MATCH",
                        "Possible match (" + p.suggestion().getScore() + "% similarity)",
                        "Compare the suggested report for '" + report.getTitle() + "' before contacting anyone.",
                        report.getId());
            }
        }
    }
}
