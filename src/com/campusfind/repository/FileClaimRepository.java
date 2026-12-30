package com.campusfind.repository;

import com.campusfind.model.Claim;
import com.campusfind.model.ClaimStatus;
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
 * Thread-safe repository storing ownership proof Claims in memory
 * and persisting every change to `data/claims.json`.
 */
public class FileClaimRepository implements Repository<Claim> {
    private final Path storageFile;
    private final Map<String, Claim> store = new ConcurrentHashMap<>();
    private final AtomicInteger idSequence = new AtomicInteger(500);

    public FileClaimRepository(Path storageFile) {
        this.storageFile = storageFile;
        loadFromDisk();
    }

    public String nextId() {
        return "CLM-" + idSequence.incrementAndGet();
    }

    @Override
    public synchronized Claim save(Claim claim) {
        store.put(claim.getId(), claim);
        persistToDisk();
        return claim;
    }

    @Override
    public Optional<Claim> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Claim> findAll() {
        List<Claim> list = new ArrayList<>(store.values());
        list.sort(Comparator.comparing(Claim::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed());
        return list;
    }

    public List<Claim> findByItemId(String itemId) {
        return findAll().stream()
                .filter(c -> itemId != null && itemId.equals(c.getItemId()))
                .toList();
    }

    @Override
    public synchronized boolean deleteById(String id) {
        Claim removed = store.remove(id);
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
            int maxSeq = 500;
            for (Object row : rows) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) rawMap;
                    Claim claim = fromMap(map);
                    store.put(claim.getId(), claim);
                    maxSeq = Math.max(maxSeq, JsonFileStore.extractNumericSuffix(claim.getId()));
                }
            }
            idSequence.set(maxSeq);
        } catch (Exception e) {
            System.err.println("Warning: could not load claims from " + storageFile + ": " + e.getMessage());
        }
    }

    private Claim fromMap(Map<String, Object> map) {
        Claim claim = new Claim();
        claim.setId(SimpleJson.str(map, "id"));
        claim.setItemId(SimpleJson.str(map, "itemId"));
        claim.setItemTitle(SimpleJson.str(map, "itemTitle"));
        claim.setClaimantUserId(SimpleJson.str(map, "claimantUserId"));
        claim.setClaimantName(SimpleJson.str(map, "claimantName"));
        claim.setClaimantRollNo(SimpleJson.str(map, "claimantRollNo"));
        claim.setClaimantDepartment(SimpleJson.str(map, "claimantDepartment"));
        claim.setClaimantEmail(SimpleJson.str(map, "claimantEmail"));
        claim.setClaimantPhone(SimpleJson.str(map, "claimantPhone"));
        claim.setProofAnswer(SimpleJson.str(map, "proofAnswer"));
        claim.setProofImagePath(SimpleJson.str(map, "proofImagePath"));
        claim.setAdditionalEvidence(SimpleJson.str(map, "additionalEvidence"));
        claim.setStatus(ClaimStatus.fromString(SimpleJson.str(map, "status")));
        claim.setReviewerNote(SimpleJson.str(map, "reviewerNote"));
        claim.setHandoverCode(SimpleJson.str(map, "handoverCode"));
        claim.setHandoverConfirmedAt(SimpleJson.str(map, "handoverConfirmedAt"));
        claim.setCreatedAt(SimpleJson.str(map, "createdAt"));
        claim.setReviewedAt(SimpleJson.str(map, "reviewedAt"));
        return claim;
    }

    private void persistToDisk() {
        List<Map<String, Object>> serialized = new ArrayList<>();
        for (Claim claim : findAll()) {
            serialized.add(claim.toStorageMap());
        }
        JsonFileStore.writeListAtomic(storageFile, serialized);
    }
}
