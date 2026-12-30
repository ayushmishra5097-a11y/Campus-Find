package com.campusfind.repository;

import com.campusfind.model.Notification;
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
 * Thread-safe persistent repository for student notifications (`data/notifications.json`).
 */
public class FileNotificationRepository implements Repository<Notification> {
    private final Path storageFile;
    private final Map<String, Notification> store = new ConcurrentHashMap<>();
    private final AtomicInteger idSequence = new AtomicInteger(2000);

    public FileNotificationRepository(Path storageFile) {
        this.storageFile = storageFile;
        loadFromDisk();
    }

    public String nextId() {
        return "NTF-" + idSequence.incrementAndGet();
    }

    @Override
    public synchronized Notification save(Notification entity) {
        store.put(entity.getId(), entity);
        persistToDisk();
        return entity;
    }

    @Override
    public Optional<Notification> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Notification> findAll() {
        List<Notification> list = new ArrayList<>(store.values());
        list.sort(Comparator.comparing(Notification::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed());
        return list;
    }

    public List<Notification> findByUserId(String userId) {
        return findAll().stream()
                .filter(n -> userId != null && userId.equals(n.getUserId()))
                .toList();
    }

    @Override
    public synchronized boolean deleteById(String id) {
        Notification removed = store.remove(id);
        if (removed != null) {
            persistToDisk();
            return true;
        }
        return false;
    }

    private void loadFromDisk() {
        String content = JsonFileStore.readOrEmpty(storageFile);
        if (content.isBlank()) return;
        try {
            int maxSeq = 2000;
            for (Object row : SimpleJson.parseArray(content)) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) rawMap;
                    Notification n = new Notification();
                    n.setId(SimpleJson.str(m, "id"));
                    n.setUserId(SimpleJson.str(m, "userId"));
                    n.setTitle(SimpleJson.str(m, "title"));
                    n.setMessage(SimpleJson.str(m, "message"));
                    n.setLinkItemId(SimpleJson.str(m, "linkItemId"));
                    n.setType(SimpleJson.str(m, "type"));
                    n.setRead(Boolean.TRUE.equals(m.get("read")));
                    n.setCreatedAt(SimpleJson.str(m, "createdAt"));
                    store.put(n.getId(), n);
                    maxSeq = Math.max(maxSeq, JsonFileStore.extractNumericSuffix(n.getId()));
                }
            }
            idSequence.set(maxSeq);
        } catch (Exception e) {
            System.err.println("Warning: could not load notifications: " + e.getMessage());
        }
    }

    private void persistToDisk() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Notification n : findAll()) {
            list.add(n.toMap());
        }
        JsonFileStore.writeListAtomic(storageFile, list);
    }
}
