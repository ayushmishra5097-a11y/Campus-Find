package com.campusfind.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Optional Neon/PostgreSQL persistence adapter.
 *
 * When DATABASE_URL is set, repository JSON snapshots are read and written through
 * PostgreSQL. This allows CampusFind to keep its simple Core Java repository model
 * while gaining database-backed persistence on Render. The adapter also falls back
 * to local JSON files if the database is temporarily unavailable.
 */
public final class PostgresJsonStore {
    private PostgresJsonStore() {}

    public static synchronized void ensureSchema(String databaseUrl) throws Exception {
        try (Connection connection = open(databaseUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS campusfind_json_store (" +
                    "store_key VARCHAR(100) PRIMARY KEY, " +
                    "json_payload JSONB NOT NULL, " +
                    "updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()" +
                    ")"
            );
        }
    }

    public static String read(String databaseUrl, String key) {
        try {
            ensureSchema(databaseUrl);
            try (Connection connection = open(databaseUrl);
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT json_payload::text FROM campusfind_json_store WHERE store_key = ?")) {
                statement.setString(1, key);
                try (ResultSet result = statement.executeQuery()) {
                    if (result.next()) return result.getString(1);
                }
            }
        } catch (Exception e) {
            System.err.println("Warning: PostgreSQL read failed for '" + key + "': " + e.getMessage());
        }
        return null;
    }

    public static void write(String databaseUrl, String key, String json) throws Exception {
        ensureSchema(databaseUrl);
        try (Connection connection = open(databaseUrl);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO campusfind_json_store(store_key, json_payload, updated_at) " +
                     "VALUES (?, CAST(? AS JSONB), NOW()) " +
                     "ON CONFLICT(store_key) DO UPDATE SET json_payload = EXCLUDED.json_payload, updated_at = NOW()")) {
            statement.setString(1, key);
            statement.setString(2, json);
            statement.executeUpdate();
        }
    }

    private static Connection open(String databaseUrl) throws Exception {
        Class.forName("org.postgresql.Driver");
        return DriverManager.getConnection(databaseUrl);
    }
}
