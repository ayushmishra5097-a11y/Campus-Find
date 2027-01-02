package com.campusfind.util;

import com.campusfind.exception.CampusFindException;
import com.campusfind.exception.ValidationException;
import com.campusfind.model.User;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;

/** A durable intent precedes each privileged change. Only its outcome can be updated. */
public final class AdminActivityLog {
    private static final int SIZE = 15;
    private final String database = System.getenv("DATABASE_URL");
    private final Path directory;
    private volatile boolean ready;

    public AdminActivityLog(Path dataDir) {
        directory = dataDir.resolve("admin-activity");
    }

    private boolean local() { return database == null || database.isBlank(); }

    private void prepare(Connection connection) throws Exception {
        if (ready) return;
        synchronized (this) {
            if (ready) return;
            try (var st = connection.createStatement()) {
                st.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS campusfind_admin_activity (
                      seq BIGSERIAL PRIMARY KEY, event_id UUID UNIQUE NOT NULL,
                      entry JSONB NOT NULL, outcome TEXT NOT NULL DEFAULT 'Pending')
                    """);
            }
            ready = true;
        }
    }

    private void write(Map<String,Object> event, String status) throws Exception {
        String id = event.get("id").toString();
        if (local()) {
            var record = new LinkedHashMap<>(event);
            record.put("status", status);
            JsonFileStore.writeObjectAtomic(directory.resolve(id + ".json"), record);
            return;
        }
        boolean start = status.equals("Pending");
        try (var conn = PostgresJsonStore.open(database)) {
            prepare(conn);
            String sql = start
                ? "INSERT INTO campusfind_admin_activity(entry,event_id) VALUES (?::jsonb,?::uuid)"
                : "UPDATE campusfind_admin_activity SET outcome=? WHERE event_id=?::uuid AND outcome='Pending'";
            try (var st = conn.prepareStatement(sql)) {
                st.setString(1, start ? SimpleJson.stringify(event) : status);
                st.setString(2, id);
                if (st.executeUpdate() != 1) throw new IllegalStateException("Unexpected activity count");
            }
        }
    }

    public <T> T perform(User actor, boolean owner, String action, String target,
                         String reason, Supplier<T> operation) {
        if (!actor.isAdmin()) return operation.get();
        reason = reason.strip();
        if (reason.isEmpty() || reason.length() > 300 || reason.indexOf(0) >= 0)
            throw new ValidationException("Enter a reason of 1 to 300 characters for the activity log.");
        // Never serialize a user, request body, verification document or code.
        Map<String,Object> entry = Map.of(
            "id", UUID.randomUUID().toString(), "at", Instant.now().toString(),
            "actor", actor.getFullName(), "actorId", actor.getId(),
            "role", owner ? "Super Admin" : "Admin", "action", action,
            "target", target, "reason", reason);
        try {
            write(entry, "Pending");
        } catch (Exception ex) {
            throw new CampusFindException("Activity log unavailable. No change made. Please try again.", 503);
        }
        boolean completed = false;
        try {
            T result = operation.get();
            completed = true;
            return result;
        } finally {
            try {
                write(entry, completed ? "Completed" : "Failed");
            } catch (Exception ex) {
                // Keep the pending record. Retrying the original change would be unsafe.
                System.err.println("Activity outcome pending for " + entry.get("id"));
            }
        }
    }

    public Map<String,Object> page(int page, String query) {
        int offset = (Math.max(1, Math.min(page, 10000000)) - 1) * SIZE;
        String term = query.strip().toLowerCase(Locale.ROOT);
        List<Map<String,Object>> rows = new ArrayList<>();
        try {
            if (local()) {
                if (Files.isDirectory(directory)) {
                    try (var paths = Files.list(directory)) {
                        for (var path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                            var row = SimpleJson.parseObject(Files.readString(path));
                            if (List.of("actor","actorId","action","target","reason","role").stream()
                                .anyMatch(k -> SimpleJson.str(row,k).toLowerCase(Locale.ROOT).contains(term))) rows.add(row);
                        }
                    }
                    rows.sort(Comparator.comparing((Map<String,Object> row) -> Instant.parse(SimpleJson.str(row,"at"))).reversed());
                    rows = rows.stream().skip(offset).limit(SIZE+1).toList();
                }
            } else {
                try (var conn = PostgresJsonStore.open(database)) {
                    prepare(conn);
                    try (var st = conn.prepareStatement("""
                            SELECT entry::text, outcome FROM campusfind_admin_activity
                            WHERE ? = '' OR strpos(lower(concat_ws(' ', entry->>'actor', entry->>'actorId',
                              entry->>'action', entry->>'target', entry->>'reason', entry->>'role')), ?) > 0
                            ORDER BY seq DESC LIMIT ? OFFSET ?
                            """)) {
                        st.setString(1,term);
                        st.setString(2,term);
                        st.setInt(3,SIZE+1);
                        st.setInt(4,offset);
                        try (var result = st.executeQuery()) {
                            while (result.next()) {
                                var row = SimpleJson.parseObject(result.getString(1));
                                row.put("status", result.getString(2));
                                rows.add(row);
                            }
                        }
                    }
                }
            }
            return Map.of("entries", rows.stream().limit(SIZE).toList(), "hasNext", rows.size() > SIZE);
        } catch (Exception ex) {
            throw new CampusFindException("Could not load the activity log. Please retry.", 503);
        }
    }
}
