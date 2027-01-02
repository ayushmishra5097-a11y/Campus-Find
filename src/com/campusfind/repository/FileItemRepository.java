package com.campusfind.repository;

import com.campusfind.model.CampusLocation;
import com.campusfind.model.FoundItem;
import com.campusfind.model.Item;
import com.campusfind.model.ItemCategory;
import com.campusfind.model.ItemStatus;
import com.campusfind.model.LostItem;
import com.campusfind.util.JsonFileStore;
import com.campusfind.util.SimpleJson;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe repository storing Items in memory (ConcurrentHashMap)
 * and persisting every change to `data/items.json` using Java NIO File I/O.
 *
 * Core Java concepts: Implements Generic interface, ConcurrentHashMap, AtomicInteger,
 * synchronized atomic file write, Polymorphic reconstruction (LostItem vs FoundItem).
 */
public class FileItemRepository implements Repository<Item> {
    private final Path storageFile;
    private final Map<String, Item> store = new ConcurrentHashMap<>();
    // The complaint store owns visibility. Never drop hidden rows during a snapshot.
    private final java.util.Set<String> hidden = ConcurrentHashMap.newKeySet();

    public void setHidden(String id, boolean hide) {
        if (hide) hidden.add(id);
        else hidden.remove(id);
    }

    public Optional<Item> forModeration(String id) {
        return Optional.ofNullable(store.get(id));
    }

    private final AtomicInteger idSequence = new AtomicInteger(100);

    public FileItemRepository(Path storageFile) {
        this.storageFile = storageFile;
        loadFromDisk();
    }

    public String nextId(String typePrefix) {
        return typePrefix + "-" + idSequence.incrementAndGet();
    }

    @Override
    public synchronized Item save(Item item) {
        store.put(item.getId(), item);
        persistToDisk();
        return item;
    }

    @Override
    public Optional<Item> findById(String id) {
        if (id == null || hidden.contains(id)) return Optional.empty();
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Item> findAll() {
        List<Item> list = new ArrayList<>(store.values());
        list.removeIf(item -> hidden.contains(item.getId()));
        list.sort(Comparator.comparing(Item::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed());
        return list;
    }

    @Override
    public synchronized boolean deleteById(String id) {
        Item removed = store.remove(id);
        if (removed != null) {
            persistToDisk();
            return true;
        }
        return false;
    }

    public boolean isEmpty() {
        return store.isEmpty();
    }

    private void loadFromDisk() {
        String content = JsonFileStore.readOrEmpty(storageFile);
        if (content.isBlank()) return;
        try {
            List<Object> rows = SimpleJson.parseArray(content);
            int maxSeq = 100;
            for (Object row : rows) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) rawMap;
                    Item item = fromMap(map);
                    store.put(item.getId(), item);
                    maxSeq = Math.max(maxSeq, JsonFileStore.extractNumericSuffix(item.getId()));
                }
            }
            idSequence.set(maxSeq);
        } catch (Exception e) {
            System.err.println("Warning: could not load items from " + storageFile + ": " + e.getMessage());
        }
    }

    /**
     * Polymorphic factory method: recreates LostItem or FoundItem based on stored `type`.
     */
    private Item fromMap(Map<String, Object> map) {
        String type = SimpleJson.str(map, "type");
        Item item;
        if ("FOUND".equalsIgnoreCase(type)) {
            FoundItem found = new FoundItem();
            found.setVerificationQuestion(SimpleJson.str(map, "verificationQuestion"));
            found.setPickupLocation(SimpleJson.str(map, "pickupLocation"));
            item = found;
        } else {
            LostItem lost = new LostItem();
            lost.setRewardNote(SimpleJson.str(map, "rewardNote"));
            lost.setRecoveredVia(SimpleJson.str(map, "recoveredVia"));
            item = lost;
        }

        item.setId(SimpleJson.str(map, "id"));
        item.setTitle(SimpleJson.str(map, "title"));
        item.setCategory(ItemCategory.fromString(SimpleJson.str(map, "category")));
        item.setLocation(CampusLocation.fromString(SimpleJson.str(map, "location")));
        item.setLocationDetail(SimpleJson.str(map, "locationDetail"));
        item.setEventDate(SimpleJson.str(map, "eventDate"));
        item.setDescription(SimpleJson.str(map, "description"));
        item.setBrand(SimpleJson.str(map, "brand"));
        item.setColor(SimpleJson.str(map, "color"));
        item.setPrivateDetails(SimpleJson.str(map, "privateDetails"));
        item.setImagePath(SimpleJson.str(map, "imagePath"));
        item.setStatus(ItemStatus.fromString(SimpleJson.str(map, "status")));
        item.setOwnerUserId(SimpleJson.str(map, "ownerUserId"));
        item.setReporterName(SimpleJson.str(map, "reporterName"));
        item.setReporterRollNo(SimpleJson.str(map, "reporterRollNo"));
        item.setReporterDepartment(SimpleJson.str(map, "reporterDepartment"));
        item.setReporterEmail(SimpleJson.str(map, "reporterEmail"));
        item.setReporterPhone(SimpleJson.str(map, "reporterPhone"));
        item.setPasskeyHash(SimpleJson.str(map, "passkeyHash"));
        item.setPasskeySalt(SimpleJson.str(map, "passkeySalt"));
        item.setCreatedAt(SimpleJson.str(map, "createdAt"));
        return item;
    }

    private void persistToDisk() {
        List<Map<String, Object>> serialized = new ArrayList<>();
        for (Item item : store.values()) {
            serialized.add(item.toStorageMap());
        }
        JsonFileStore.writeListAtomic(storageFile, serialized);
    }
}
