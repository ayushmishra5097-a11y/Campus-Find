package com.campusfind.repository;

import com.campusfind.model.AbuseReport;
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
 * Thread-safe persistent repository for student abuse/spam reports (`data/abuse_reports.json`).
 */
public class FileAbuseReportRepository implements Repository<AbuseReport> {
    private final Path storageFile;
    private final Map<String, AbuseReport> store = new ConcurrentHashMap<>();
    private final AtomicInteger idSequence = new AtomicInteger(3000);

    public FileAbuseReportRepository(Path storageFile) {
        this.storageFile = storageFile;
        loadFromDisk();
    }

    public String nextId() {
        return "ABU-" + idSequence.incrementAndGet();
    }

    @Override
    public synchronized AbuseReport save(AbuseReport entity) {
        store.put(entity.getId(), entity);
        persistToDisk();
        return entity;
    }

    @Override
    public Optional<AbuseReport> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<AbuseReport> findAll() {
        List<AbuseReport> list = new ArrayList<>(store.values());
        list.sort(Comparator.comparing(AbuseReport::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed());
        return list;
    }

    @Override
    public synchronized boolean deleteById(String id) {
        AbuseReport removed = store.remove(id);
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
            int maxSeq = 3000;
            for (Object row : SimpleJson.parseArray(content)) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) rawMap;
                    AbuseReport r = new AbuseReport();
                    r.setId(SimpleJson.str(m, "id"));
                    r.setItemId(SimpleJson.str(m, "itemId"));
                    r.setItemTitle(SimpleJson.str(m, "itemTitle"));
                    r.setReporterUserId(SimpleJson.str(m, "reporterUserId"));
                    r.setReporterName(SimpleJson.str(m, "reporterName"));
                    r.setReason(SimpleJson.str(m, "reason"));
                    r.setDetails(SimpleJson.str(m, "details"));
                    r.setStatus(SimpleJson.str(m, "status"));
                    r.setCreatedAt(SimpleJson.str(m, "createdAt"));
                    store.put(r.getId(), r);
                    maxSeq = Math.max(maxSeq, JsonFileStore.extractNumericSuffix(r.getId()));
                }
            }
            idSequence.set(maxSeq);
        } catch (Exception e) {
            System.err.println("Warning: could not load abuse reports: " + e.getMessage());
        }
    }

    private void persistToDisk() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (AbuseReport r : findAll()) {
            list.add(r.toMap());
        }
        JsonFileStore.writeListAtomic(storageFile, list);
    }
}
