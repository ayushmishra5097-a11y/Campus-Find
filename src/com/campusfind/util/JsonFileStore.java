package com.campusfind.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/**
 * Shared atomic JSON file persistence helper used by all File*Repository classes.
 * Eliminates duplicate disk-write and ID-parsing logic across repositories.
 *
 * Core Java concepts: Java NIO, atomic temp-file replacement, defensive error handling.
 */
public final class JsonFileStore {
    private JsonFileStore() {}

    public static String readOrEmpty(Path storageFile) {
        String databaseUrl = System.getenv("DATABASE_URL");
        if (databaseUrl != null && !databaseUrl.isBlank()) {
            String stored = PostgresJsonStore.read(databaseUrl, storageKey(storageFile));
            if (stored != null) return stored;
        }
        try {
            if (!Files.exists(storageFile)) {
                return "";
            }
            String local = Files.readString(storageFile, StandardCharsets.UTF_8);
            if (databaseUrl != null && !databaseUrl.isBlank() && !local.isBlank()) {
                try {
                    PostgresJsonStore.write(databaseUrl, storageKey(storageFile), local);
                    System.out.println("[CampusFind] Migrated local " + storageFile.getFileName() + " to PostgreSQL.");
                } catch (Exception e) {
                    System.err.println("Warning: could not migrate " + storageFile.getFileName()
                            + " to PostgreSQL (" + e.getClass().getSimpleName() + ").");
                }
            }
            return local;
        } catch (IOException e) {
            System.err.println("Warning: could not read " + storageFile + ": " + e.getMessage());
            return "";
        }
    }

    public static void writeListAtomic(Path storageFile, List<Map<String, Object>> records) {
        String databaseUrl = System.getenv("DATABASE_URL");
        String json = SimpleJson.stringifyPretty(records);
        if (databaseUrl != null && !databaseUrl.isBlank()) {
            try {
                PostgresJsonStore.write(databaseUrl, storageKey(storageFile), json);
            } catch (Exception e) {
                System.err.println("Warning: PostgreSQL write failed (" + e.getClass().getSimpleName()
                        + "); falling back to local JSON.");
            }
        }
        try {
            if (storageFile.getParent() != null) {
                Files.createDirectories(storageFile.getParent());
            }
            Path tempFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
            Files.writeString(tempFile, json, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to persist data to " + storageFile, e);
        }
    }

    public static void writeObjectAtomic(Path storageFile, Map<String, Object> record) {
        String databaseUrl = System.getenv("DATABASE_URL");
        String json = SimpleJson.stringifyPretty(record);
        if (databaseUrl != null && !databaseUrl.isBlank()) {
            try {
                PostgresJsonStore.write(databaseUrl, storageKey(storageFile), json);
            } catch (Exception e) {
                System.err.println("Warning: PostgreSQL write failed (" + e.getClass().getSimpleName()
                        + "); falling back to local JSON.");
            }
        }
        try {
            if (storageFile.getParent() != null) {
                Files.createDirectories(storageFile.getParent());
            }
            Path tempFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
            Files.writeString(tempFile, json, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to persist data to " + storageFile, e);
        }
    }

    public static int extractNumericSuffix(String id) {
        if (id == null) return 0;
        int dash = id.lastIndexOf('-');
        if (dash < 0 || dash == id.length() - 1) return 0;
        try {
            return Integer.parseInt(id.substring(dash + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String storageKey(Path storageFile) {
        String name = storageFile.getFileName().toString();
        if (name.toLowerCase().endsWith(".json")) {
            return name.substring(0, name.length() - 5);
        }
        return name;
    }
}
