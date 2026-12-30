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

    public static void writePrivateImage(String databaseUrl, String key, String contentType, byte[] bytes) throws Exception {
        try (Connection connection = open(databaseUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS campusfind_private_images (" +
                    "image_key TEXT PRIMARY KEY, content_type TEXT NOT NULL, image_bytes BYTEA NOT NULL, " +
                    "updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW())"
            );
        }
        try (Connection connection = open(databaseUrl);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO campusfind_private_images(image_key, content_type, image_bytes, updated_at) " +
                     "VALUES (?, ?, ?, NOW()) ON CONFLICT(image_key) DO UPDATE SET " +
                     "content_type = EXCLUDED.content_type, image_bytes = EXCLUDED.image_bytes, updated_at = NOW()")) {
            statement.setString(1, key);
            statement.setString(2, contentType);
            statement.setBytes(3, bytes);
            statement.executeUpdate();
        }
    }

    public static byte[] readPrivateImage(String databaseUrl, String key) throws Exception {
        try (Connection connection = open(databaseUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS campusfind_private_images (" +
                    "image_key TEXT PRIMARY KEY, content_type TEXT NOT NULL, image_bytes BYTEA NOT NULL, " +
                    "updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW())"
            );
        }
        try (Connection connection = open(databaseUrl);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT image_bytes FROM campusfind_private_images WHERE image_key = ?")) {
            statement.setString(1, key);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getBytes(1) : null;
            }
        }
    }

    private static Connection open(String databaseUrl) throws Exception {
        Class.forName("org.postgresql.Driver");
        return DriverManager.getConnection(databaseUrl);
    }
}
