package com.campusfind.service;

import com.campusfind.exception.ItemNotFoundException;
import com.campusfind.exception.UnauthorizedException;
import com.campusfind.exception.ValidationException;
import com.campusfind.model.CampusLocation;
import com.campusfind.model.FoundItem;
import com.campusfind.model.Item;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.LostItem;
import com.campusfind.model.User;
import com.campusfind.repository.FileItemRepository;
import com.campusfind.util.SimpleJson;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Business logic layer for reporting, paginated search, filtering, sorting, and stats.
 *
 * Simplified 60-second report workflow:
 *  - Required: item name, category, location, date (defaults to today), short description
 *  - Optional: photo, brand, color, privateDetails, verificationQuestion, pickupLocation, rewardNote
 *  - User details auto-populated from authenticated session!
 */
public class ItemService {
    private final FileItemRepository itemRepo;
    private final StorageService storageService;
    private final MatchingService matchingService;
    private final NotificationService notificationService;

    public ItemService(FileItemRepository itemRepo,
                       StorageService storageService,
                       MatchingService matchingService,
                       NotificationService notificationService) {
        this.itemRepo = itemRepo;
        this.storageService = storageService;
        this.matchingService = matchingService;
        this.notificationService = notificationService;
    }

    // Serialize retries by reporter, without locking the whole service during a photo upload.
    private final Object[] reportLocks = java.util.stream.Stream.generate(Object::new).limit(128).toArray();

    private Object reportLock(String owner) {
        return reportLocks[Math.floorMod(java.util.Objects.hashCode(owner), reportLocks.length)];
    }

    public static final class DuplicateReport extends com.campusfind.exception.CampusFindException {
        public final String reportId;
        public final boolean exact;
        DuplicateReport(String reportId, boolean exact) {
            super(exact ? "This report is already active. Open it to make changes."
                    : "You have a similar active report. Is this a different item?", 409);
            this.reportId = reportId;
            this.exact = exact;
        }
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\p{M}]+", " ").strip();
    }

    private static boolean similar(String first, String second) {
        if (first.equals(second)) return !first.isEmpty();
        Set<String> words = new TreeSet<>(Arrays.asList(first.split(" ")));
        Set<String> other = new TreeSet<>(Arrays.asList(second.split(" ")));
        int longer = Math.max(words.size(), other.size());
        words.retainAll(other);
        return words.size() >= 2 && words.size() * 3 >= longer * 2;
    }

    private void checkDuplicate(String owner, String self, String type, String date, CampusLocation place,
                                String title, String description, Map<String,Object> body) {
        String name = normalize(title), text = normalize(description);
        String candidate = null;
        for (Item old : itemRepo.findAll()) {
            if (old.getStatus() == ItemStatus.RETURNED || old.getId().equals(self)
                    || !java.util.Objects.equals(owner, old.getOwnerUserId()) || !type.equals(old.getItemType())
                    || !date.equals(old.getEventDate()) || place != old.getLocation()) continue;
            String other = normalize(old.getTitle()), details = normalize(old.getDescription());
            if (name.equals(other) && text.equals(details)) throw new DuplicateReport(old.getId(), true);
            if (candidate == null && (name.equals(other) || (similar(name, other) && similar(text, details))))
                candidate = old.getId();
        }
        if (candidate != null && !candidate.equals(SimpleJson.str(body, "distinctFrom")))
            throw new DuplicateReport(candidate, false);
    }

    public Item createItem(Map<String, Object> body, User currentUser) {
        synchronized (reportLock(currentUser.getId())) {
            return createReport(body, currentUser);
        }
    }

    private Item createReport(Map<String, Object> body, User currentUser) {
        String type = SimpleJson.str(body, "type").toUpperCase();
        if (!"LOST".equals(type) && !"FOUND".equals(type)) {
            throw new ValidationException("Item type must be LOST or FOUND.");
        }

        String title = requireNonBlank(SimpleJson.str(body, "title"), "Item name");
        String description = requireNonBlank(SimpleJson.str(body, "description"), "Short description");
        if (title.length() > 120) {
            throw new ValidationException("Item name must be 120 characters or fewer.");
        }

        String eventDate = SimpleJson.str(body, "eventDate");
        if (eventDate.isEmpty()) {
            eventDate = LocalDate.now().toString();
        }
        validateEventDate(eventDate);

        checkDuplicate(currentUser.getId(), null, type, eventDate,
                CampusLocation.fromString(SimpleJson.str(body, "location")), title, description, body);

        // Public item photos live in /media/items/* (separate from private ID/proof files)
        String imageDataUrl = SimpleJson.str(body, "imageDataUrl");
        String savedImagePath = imageDataUrl.isEmpty() ? "" : storageService.savePublicItemImage(imageDataUrl);

        Item item;
        if ("FOUND".equals(type)) {
            FoundItem found = new FoundItem();
            String vq = SimpleJson.str(body, "verificationQuestion");
            found.setVerificationQuestion(vq.isEmpty()
                    ? "Describe a unique mark, color detail, or proof showing this item is yours."
                    : vq);
            found.setPickupLocation(SimpleJson.str(body, "pickupLocation"));
            found.setId(itemRepo.nextId("FND"));
            item = found;
        } else {
            LostItem lost = new LostItem();
            lost.setRewardNote(SimpleJson.str(body, "rewardNote"));
            lost.setId(itemRepo.nextId("LST"));
            item = lost;
        }

        item.setTitle(title);
        item.setCategory(ItemCategory.fromString(SimpleJson.str(body, "category")));
        item.setLocation(CampusLocation.fromString(SimpleJson.str(body, "location")));
        item.setLocationDetail(SimpleJson.str(body, "locationDetail"));
        item.setEventDate(eventDate);
        item.setDescription(description);
        item.setBrand(SimpleJson.str(body, "brand"));
        item.setColor(SimpleJson.str(body, "color"));
        item.setPrivateDetails(SimpleJson.str(body, "privateDetails"));
        item.setImagePath(savedImagePath);
        item.setStatus(ItemStatus.OPEN);
        item.setOwnerUserId(currentUser.getId());
        item.setReporterName(currentUser.getFullName());
        item.setReporterRollNo(currentUser.getRollNo());
        item.setReporterDepartment(currentUser.getDepartment());
        item.setReporterEmail(currentUser.getEmail());
        item.setReporterPhone(currentUser.getPhone());
        item.setCreatedAt(Instant.now().toString());

        // Two simultaneous opposite reports must trigger only one pair of alerts.
        synchronized (matchingService) {
            Item saved = itemRepo.save(item);
            matchingService.notifyMatch(saved, notificationService);
            return saved;
        }
    }

    public Item updateItem(String id, Map<String, Object> body, User currentUser) {
        synchronized (reportLock(getById(id).getOwnerUserId())) {
            return editReport(id, body, currentUser);
        }
    }

    private Item editReport(String id, Map<String, Object> body, User currentUser) {
        Item item = getById(id);
        verifyAuthorized(item, currentUser);
        if (item.getStatus() == ItemStatus.RETURNED) {
            throw new ValidationException("A returned item can no longer be edited.");
        }

        // Validate before touching the live repository object.
        String title = SimpleJson.str(body, "title").trim();
        String description = SimpleJson.str(body, "description").trim();
        String eventDate = SimpleJson.str(body, "eventDate");
        if (title.length() > 120) throw new ValidationException("Item name must be 120 characters or fewer.");
        if (description.length() > 1000) throw new ValidationException("Description must be 1000 characters or fewer.");
        if (!eventDate.isBlank()) validateEventDate(eventDate);
        String location = SimpleJson.str(body, "location");
        String nextTitle = title.isBlank() ? item.getTitle() : title;
        String nextDescription = description.isBlank() ? item.getDescription() : description;
        String nextDate = eventDate.isBlank() ? item.getEventDate() : eventDate;
        CampusLocation nextLocation = location.isBlank() ? item.getLocation() : CampusLocation.fromString(location);
        if (!nextTitle.equals(item.getTitle()) || !nextDescription.equals(item.getDescription())
                || !nextDate.equals(item.getEventDate()) || nextLocation != item.getLocation())
            checkDuplicate(item.getOwnerUserId(), id, item.getItemType(), nextDate, nextLocation,
                    nextTitle, nextDescription, body);
        var previousMatch = matchingService.partnerId(item);
        String image = SimpleJson.str(body, "imageDataUrl");
        if (!image.isBlank()) item.setImagePath(storageService.savePublicItemImage(image));

        if (!title.isBlank()) item.setTitle(title);
        if (!description.isBlank()) item.setDescription(description);
        if (!eventDate.isBlank()) item.setEventDate(eventDate);
        String category = SimpleJson.str(body, "category");
        if (!category.isBlank()) item.setCategory(ItemCategory.fromString(category));
        item.setLocation(nextLocation);
        if (body.containsKey("locationDetail")) item.setLocationDetail(SimpleJson.str(body, "locationDetail").trim());
        if (body.containsKey("brand")) item.setBrand(SimpleJson.str(body, "brand"));
        if (body.containsKey("color")) item.setColor(SimpleJson.str(body, "color"));
        if (body.containsKey("privateDetails")) item.setPrivateDetails(SimpleJson.str(body, "privateDetails"));

        if ("FOUND".equals(item.getItemType())) {
            FoundItem found = (FoundItem) item;
            String question = SimpleJson.str(body, "verificationQuestion");
            if (!question.isBlank()) found.setVerificationQuestion(question.trim());
            found.setPickupLocation(SimpleJson.str(body, "pickupLocation"));
        } else {
            LostItem lost = (LostItem) item;
            lost.setRewardNote(SimpleJson.str(body, "rewardNote"));
        }

        Item saved = itemRepo.save(item);
        if (!java.util.Objects.equals(previousMatch, matchingService.partnerId(saved)))
            matchingService.notifyMatch(saved, notificationService);
        return saved;
    }

    private void validateEventDate(String eventDate) {
        try {
            LocalDate date = LocalDate.parse(eventDate);
            if (date.isAfter(LocalDate.now())) {
                throw new ValidationException("The reported date cannot be in the future.");
            }
        } catch (DateTimeParseException e) {
            throw new ValidationException("Enter a valid date in YYYY-MM-DD format.");
        }
    }

    void setHidden(String id, boolean hidden) {
        itemRepo.setHidden(id, hidden);
    }

    public java.util.Optional<Item> forModeration(String id) {
        return itemRepo.forModeration(id);
    }

    public Item getById(String id) {
        return itemRepo.findById(id)
                .orElseThrow(() -> new ItemNotFoundException("Item not found: " + id));
    }

    /**
     * Paginated, sortable search across type, status, category, location, and keyword query.
     */
    public Map<String, Object> searchItemsPaginated(String type,
                                                    String status,
                                                    String category,
                                                    String location,
                                                    String query,
                                                    String sort,
                                                    int page,
                                                    int size,
                                                    User currentUser) {
        String q = query == null ? "" : query.trim().toLowerCase();
        int safeSize = Math.max(1, Math.min(50, size));
        int safePage = Math.max(1, page);

        Comparator<Item> comparator = switch (sort == null ? "newest" : sort.toLowerCase()) {
            case "oldest"    -> Comparator.comparing(Item::getCreatedAt, Comparator.nullsLast(String::compareTo));
            case "date_asc"  -> Comparator.comparing(Item::getEventDate, Comparator.nullsLast(String::compareTo));
            case "date_desc" -> Comparator.comparing(Item::getEventDate, Comparator.nullsLast(String::compareTo)).reversed();
            default          -> Comparator.comparing(Item::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed();
        };

        List<Item> filtered = itemRepo.findAll().stream()
                .filter(item -> isBlank(type) || "ALL".equalsIgnoreCase(type) || item.getItemType().equalsIgnoreCase(type))
                .filter(item -> isBlank(status) || "ALL".equalsIgnoreCase(status) || item.getStatus().name().equalsIgnoreCase(status))
                .filter(item -> isBlank(category) || "ALL".equalsIgnoreCase(category) || item.getCategory().name().equalsIgnoreCase(category))
                .filter(item -> isBlank(location) || "ALL".equalsIgnoreCase(location) || item.getLocation().name().equalsIgnoreCase(location))
                .filter(item -> q.isEmpty() || matchesQuery(item, q))
                .sorted(comparator)
                .toList();

        int total = filtered.size();
        int totalPages = Math.max(1, (int) Math.ceil((double) total / safeSize));
        int clampedPage = Math.min(safePage, totalPages);
        int fromIdx = (clampedPage - 1) * safeSize;
        int toIdx = Math.min(fromIdx + safeSize, total);

        List<Map<String, Object>> pageItems = fromIdx >= total
                ? List.of()
                : filtered.subList(fromIdx, toIdx).stream()
                        .map(i -> i.toPublicMap(isOwnerOrAdmin(i, currentUser)))
                        .toList();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", pageItems);
        result.put("page", clampedPage);
        result.put("size", safeSize);
        result.put("total", total);
        result.put("totalPages", totalPages);
        return result;
    }

    public void deleteItem(String id, User currentUser) {
        Item item = getById(id);
        verifyAuthorized(item, currentUser);
        itemRepo.deleteById(id);
    }

    public boolean isOwnerOrAdmin(Item item, User user) {
        if (user == null) return false;
        if (user.isAdmin()) return true;
        return item.getOwnerUserId() != null && item.getOwnerUserId().equals(user.getId());
    }

    public void verifyAuthorized(Item item, User currentUser) {
        if (isOwnerOrAdmin(item, currentUser)) {
            return;
        }
        throw new UnauthorizedException("Only the student who posted this item or Campus Admin can manage it.");
    }

    public List<Item> findByOwner(String userId) {
        return itemRepo.findAll().stream()
                .filter(i -> userId != null && userId.equals(i.getOwnerUserId()))
                .toList();
    }

    public Map<String, Object> getStats(long pendingClaimsCount, long registeredStudents) {
        List<Item> all = itemRepo.findAll();
        long lostOpen = all.stream().filter(i -> "LOST".equals(i.getItemType()) && i.getStatus() != ItemStatus.RETURNED).count();
        long foundOpen = all.stream().filter(i -> "FOUND".equals(i.getItemType()) && i.getStatus() != ItemStatus.RETURNED).count();
        long returned = all.stream().filter(i -> i.getStatus() == ItemStatus.RETURNED)
                .map(i -> i instanceof LostItem lost && !lost.getRecoveredVia().isBlank()
                        ? lost.getRecoveredVia() : i.getId())
                .distinct().count();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalItems", all.size());
        stats.put("lostOpen", lostOpen);
        stats.put("foundOpen", foundOpen);
        stats.put("returned", returned);
        stats.put("pendingClaims", pendingClaimsCount);
        stats.put("verifiedStudents", registeredStudents);
        return stats;
    }

    private boolean matchesQuery(Item item, String q) {
        return containsIgnoreCase(item.getId(), q)
                || containsIgnoreCase(item.getTitle(), q)
                || containsIgnoreCase(item.getDescription(), q)
                || containsIgnoreCase(item.getBrand(), q)
                || containsIgnoreCase(item.getColor(), q)
                || containsIgnoreCase(item.getCategory().getDisplayName(), q)
                || containsIgnoreCase(item.getLocation().getDisplayName(), q)
                || containsIgnoreCase(item.getLocationDetail(), q);
    }

    private boolean containsIgnoreCase(String value, String lowerQuery) {
        return value != null && value.toLowerCase().contains(lowerQuery);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(fieldName + " is required.");
        }
        return value.trim();
    }
}
