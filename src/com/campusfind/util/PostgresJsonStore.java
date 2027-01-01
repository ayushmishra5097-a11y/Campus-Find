package com.campusfind.util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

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

    public static String toJdbcUrl(String databaseUrl) {
        return parseConnectionString(databaseUrl).jdbcUrl;
    }

    static ParsedConnection parseConnectionString(String databaseUrl) {
        if (databaseUrl == null || databaseUrl.isBlank()) {
            throw new IllegalArgumentException("DATABASE_URL is required.");
        }
        String uriText = databaseUrl.trim();
        if (uriText.regionMatches(true, 0, "jdbc:", 0, "jdbc:".length())) {
            uriText = uriText.substring("jdbc:".length());
        }

        URI uri;
        try {
            uri = new URI(uriText);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("DATABASE_URL is not a valid PostgreSQL connection URI.");
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"postgresql".equalsIgnoreCase(scheme) && !"postgres".equalsIgnoreCase(scheme))
                || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("DATABASE_URL must be a PostgreSQL URI without a fragment.");
        }

        String rawUserInfo = uri.getRawUserInfo();
        int credentialSeparator = rawUserInfo == null ? -1 : rawUserInfo.indexOf(':');
        if (credentialSeparator <= 0 || credentialSeparator == rawUserInfo.length() - 1) {
            throw new IllegalArgumentException("DATABASE_URL must contain an encoded username and password.");
        }
        String username = decodeUriComponent(rawUserInfo.substring(0, credentialSeparator));
        String password = decodeUriComponent(rawUserInfo.substring(credentialSeparator + 1));
        String host = uri.getHost();
        if (username.isBlank() || password.isBlank() || host == null || host.isBlank()) {
            throw new IllegalArgumentException("DATABASE_URL must contain valid credentials and a hostname.");
        }

        int port = uri.getPort() < 0 ? 5432 : uri.getPort();
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("DATABASE_URL contains an invalid PostgreSQL port.");
        }
        String rawPath = uri.getRawPath();
        if (rawPath == null || !rawPath.startsWith("/") || rawPath.length() == 1
                || rawPath.substring(1).contains("/")) {
            throw new IllegalArgumentException("DATABASE_URL must contain one database name.");
        }
        String databaseName = decodeUriComponent(rawPath.substring(1));
        if (databaseName.isBlank()) {
            throw new IllegalArgumentException("DATABASE_URL must contain a database name.");
        }

        Map<String, String> parameters = parseConnectionParameters(uri.getRawQuery());
        String sslMode = parameters.get("sslmode");
        if (sslMode == null) {
            sslMode = "require";
            parameters.put("sslmode", sslMode);
        }
        String normalizedSslMode = sslMode.toLowerCase(Locale.ROOT);
        if (!"require".equals(normalizedSslMode) && !"verify-ca".equals(normalizedSslMode)
                && !"verify-full".equals(normalizedSslMode)) {
            throw new IllegalArgumentException("DATABASE_URL must require TLS (sslmode=require or stronger).");
        }
        String channelBinding = parameters.get("channelBinding");
        if (channelBinding != null && !Set.of("disable", "prefer", "require")
                .contains(channelBinding.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("DATABASE_URL contains an unsupported channel-binding mode.");
        }

        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        parameters.forEach(properties::setProperty);

        String jdbcHost = host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
        String jdbcUrl = "jdbc:postgresql://" + jdbcHost + ":" + port + rawPath
                + "?sslmode=" + normalizedSslMode;
        return new ParsedConnection(jdbcUrl, databaseName, properties);
    }

    private static Map<String, String> parseConnectionParameters(String rawQuery) {
        Map<String, String> parameters = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return parameters;

        for (String pair : rawQuery.split("&", -1)) {
            int separator = pair.indexOf('=');
            if (pair.isEmpty() || separator <= 0) {
                throw new IllegalArgumentException("DATABASE_URL contains an invalid connection parameter.");
            }
            String name = normalizeParameterName(decodeUriComponent(pair.substring(0, separator)));
            String value = decodeUriComponent(pair.substring(separator + 1));
            if (name.isBlank() || "user".equalsIgnoreCase(name) || "password".equalsIgnoreCase(name)
                    || parameters.putIfAbsent(name, value) != null) {
                throw new IllegalArgumentException("DATABASE_URL contains a duplicate or unsupported credential parameter.");
            }
        }
        return parameters;
    }

    private static String normalizeParameterName(String name) {
        if ("sslmode".equalsIgnoreCase(name)) return "sslmode";
        if ("channel_binding".equalsIgnoreCase(name) || "channelbinding".equalsIgnoreCase(name)) {
            return "channelBinding";
        }
        return name;
    }

    private static String decodeUriComponent(String value) {
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("DATABASE_URL contains invalid percent-encoding.");
        }
    }

    public static void testConnection(String databaseUrl) throws Exception {
        try (Connection connection = open(databaseUrl);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("Neon connectivity test did not return the expected result.");
            }
        }
    }

    // The schema is shared by every repository. Retry on failure or a database switch.
    private static String initializedDatabase;

    public static synchronized void ensureSchema(String databaseUrl) throws Exception {
        if (databaseUrl != null && databaseUrl.equals(initializedDatabase)) return;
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
        initializedDatabase = databaseUrl;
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
            // A failed read must never look like a missing account store on startup.
            throw new IllegalStateException("PostgreSQL read failed for " + key + " (" + e.getClass().getSimpleName() + ").");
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

    public static void writeIfAbsent(String databaseUrl, String key, String json) throws Exception {
        ensureSchema(databaseUrl);
        try (Connection connection = open(databaseUrl);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO campusfind_json_store(store_key, json_payload, updated_at) " +
                     "VALUES (?, CAST(? AS JSONB), NOW()) ON CONFLICT(store_key) DO NOTHING")) {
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
        ParsedConnection parsed = parseConnectionString(databaseUrl);
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("PostgreSQL JDBC driver is missing from the runtime classpath.");
        }
        try {
            return DriverManager.getConnection(parsed.jdbcUrl, parsed.properties);
        } catch (SQLException e) {
            throw new SQLException(
                    "PostgreSQL connection failed. Check the Neon URL, credentials, TLS settings, and network.",
                    e.getSQLState()
            );
        }
    }

    static final class ParsedConnection {
        final String jdbcUrl;
        final String databaseName;
        final Properties properties;

        private ParsedConnection(String jdbcUrl, String databaseName, Properties properties) {
            this.jdbcUrl = jdbcUrl;
            this.databaseName = databaseName;
            this.properties = properties;
        }
    }
}
