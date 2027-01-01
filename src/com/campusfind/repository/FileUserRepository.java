package com.campusfind.repository;

import com.campusfind.model.IdentityStatus;
import com.campusfind.model.User;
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
 * Thread-safe repository storing registered User accounts in memory
 * and persisting them atomically to `data/users.json`.
 */
public class FileUserRepository implements Repository<User> {
    private final Path storageFile;
    private final Map<String, User> byId = new ConcurrentHashMap<>();
    private final Map<String, String> emailToId = new ConcurrentHashMap<>();
    private final AtomicInteger idSequence = new AtomicInteger(1010);

    public FileUserRepository(Path storageFile) {
        this.storageFile = storageFile;
        loadFromDisk();
    }

    public String nextId() {
        return "USR-" + idSequence.incrementAndGet();
    }

    @Override
    public synchronized User save(User user) {
        User prev = byId.put(user.getId(), user);
        if (prev != null && prev.getEmail() != null && !prev.getEmail().equalsIgnoreCase(user.getEmail())) {
            emailToId.remove(normalizeEmail(prev.getEmail()));
        }
        if (user.getEmail() != null) {
            emailToId.put(normalizeEmail(user.getEmail()), user.getId());
        }
        persistToDisk();
        return user;
    }

    @Override
    public Optional<User> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(byId.get(id));
    }

    public Optional<User> findByEmail(String email) {
        if (email == null || email.isBlank()) return Optional.empty();
        String id = emailToId.get(normalizeEmail(email));
        return id == null ? Optional.empty() : findById(id);
    }

    public Optional<User> findByRollNo(String rollNo) {
        if (rollNo == null || rollNo.isBlank()) return Optional.empty();
        String target = rollNo.trim();
        return byId.values().stream()
                .filter(u -> u.getRollNo() != null && u.getRollNo().equalsIgnoreCase(target))
                .findFirst();
    }

    @Override
    public List<User> findAll() {
        List<User> list = new ArrayList<>(byId.values());
        list.sort(Comparator.comparing(User::getCreatedAt, Comparator.nullsLast(String::compareTo)).reversed());
        return list;
    }

    @Override
    public synchronized boolean deleteById(String id) {
        User removed = byId.remove(id);
        if (removed != null) {
            if (removed.getEmail() != null) {
                emailToId.remove(normalizeEmail(removed.getEmail()));
            }
            persistToDisk();
            return true;
        }
        return false;
    }

    public boolean isEmpty() {
        return byId.isEmpty();
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }

    private void loadFromDisk() {
        String content = JsonFileStore.readOrEmpty(storageFile);
        if (content.isBlank()) return;
        try {
            List<Object> rows = SimpleJson.parseArray(content);
            int maxSeq = 1010;
            for (Object row : rows) {
                if (row instanceof Map<?, ?> rawMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) rawMap;
                    User user = fromMap(map);
                    byId.put(user.getId(), user);
                    if (user.getEmail() != null && !user.getEmail().isBlank()) {
                        emailToId.put(normalizeEmail(user.getEmail()), user.getId());
                    }
                    maxSeq = Math.max(maxSeq, JsonFileStore.extractNumericSuffix(user.getId()));
                }
            }
            idSequence.set(maxSeq);
        } catch (Exception e) {
            System.err.println("Warning: could not load users from " + storageFile + ": " + e.getMessage());
        }
    }

    private User fromMap(Map<String, Object> map) {
        User u = new User();
        u.setId(SimpleJson.str(map, "id"));
        u.setFullName(SimpleJson.str(map, "fullName"));
        u.setEmail(SimpleJson.str(map, "email"));
        u.setEmailVerified(Boolean.TRUE.equals(map.get("emailVerified")));
        u.setIdentityStatus(IdentityStatus.fromString(SimpleJson.str(map, "identityStatus")));
        u.setIdentityNote(SimpleJson.str(map, "identityNote"));
        u.setRollNo(SimpleJson.str(map, "rollNo"));
        u.setDepartment(SimpleJson.str(map, "department"));
        u.setSemester(SimpleJson.str(map, "semester"));
        u.setCollegeName(SimpleJson.str(map, "collegeName"));
        u.setPhone(SimpleJson.str(map, "phone"));
        u.setIdCardProofPath(SimpleJson.str(map, "idCardProofPath"));
        u.setRole(SimpleJson.str(map, "role").isEmpty() ? User.ROLE_STUDENT : SimpleJson.str(map, "role"));
        u.setGoogleSubject(SimpleJson.str(map, "googleSubject"));
        u.setPasswordHash(SimpleJson.str(map, "passwordHash"));
        u.setPasswordSalt(SimpleJson.str(map, "passwordSalt"));
        u.setCreatedAt(SimpleJson.str(map, "createdAt"));
        return u;
    }

    /** Publish the new role only once the authoritative store has accepted the change. */
    public synchronized void saveAdminAccess(User target, boolean grant) {
        String role = grant ? User.ROLE_ADMIN : User.ROLE_STUDENT;
        persistAccountChange(target, Map.of("role", role));
        target.setRole(role);
    }

    public synchronized void savePassword(User target, String salt, String hash) {
        persistAccountChange(target, Map.of("passwordSalt", salt, "passwordHash", hash));
        target.setPasswordSalt(salt);
        target.setPasswordHash(hash);
    }

    public synchronized Optional<User> findByGoogleSubject(String subject) {
        if (subject == null || subject.isBlank()) return Optional.empty();
        return byId.values().stream().filter(u -> subject.equals(u.getGoogleSubject())).findFirst();
    }

    public synchronized void linkGoogle(User target, String subject) {
        if (subject.isBlank() || !target.getGoogleSubject().isEmpty() || findByGoogleSubject(subject).isPresent())
            throw new IllegalStateException("Google identity already linked.");
        persistAccountChange(target, Map.of("googleSubject", subject));
        target.setGoogleSubject(subject);
    }

    private void persistAccountChange(User target, Map<String,String> changes) {
        if (byId.get(target.getId()) != target) throw new IllegalStateException("Account changed.");
        List<Map<String,Object>> rows = new ArrayList<>();
        for (User user : findAll()) {
            Map<String,Object> row = user.toStorageMap();
            if (user == target) row.putAll(changes);
            rows.add(row);
        }
        String db = System.getenv("DATABASE_URL");
        if (db == null || db.isBlank()) {
            JsonFileStore.writeListAtomic(storageFile, rows);
        } else {
            try {
                com.campusfind.util.PostgresJsonStore.write(db, "users", SimpleJson.stringify(rows));
            } catch (Exception ex) {
                throw new IllegalStateException("Cannot persist account change.", ex);
            }
        }
    }

    private void persistToDisk() {
        List<Map<String, Object>> serialized = new ArrayList<>();
        for (User user : findAll()) {
            serialized.add(user.toStorageMap());
        }
        JsonFileStore.writeListAtomic(storageFile, serialized);
    }
}
