package com.campusfind.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Central configuration loader supporting `dev` and `prod` profiles.
 *
 * Precedence (highest to lowest):
 *   1. OS environment variables (e.g. Render / Docker env vars like PORT, APP_ENV)
 *   2. Profile properties file (`application-dev.properties` or `application-prod.properties`)
 *   3. Safe built-in defaults
 *
 * Core Java concepts: java.util.Properties, Path, Try-with-resources, System.getenv().
 */
public final class AppConfig {
    private final String env;
    private final Properties props = new Properties();

    private AppConfig(String env) {
        this.env = env;
        loadPropertiesFile(Path.of("application-" + env + ".properties"));
    }

    public static AppConfig load() {
        String env = System.getenv("APP_ENV");
        if (env == null || env.isBlank()) {
            env = System.getProperty("app.env", "dev");
        }
        env = env.trim().toLowerCase();
        if (!"prod".equals(env) && !"dev".equals(env)) {
            env = "dev";
        }
        return new AppConfig(env);
    }

    private void loadPropertiesFile(Path file) {
        if (!Files.exists(file)) return;
        try (InputStream is = Files.newInputStream(file)) {
            props.load(is);
        } catch (IOException e) {
            System.err.println("Warning: could not read config file " + file + ": " + e.getMessage());
        }
    }

    public String get(String envKey, String propKey, String defaultValue) {
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String propVal = props.getProperty(propKey);
        if (propVal != null && !propVal.isBlank()) {
            return propVal.trim();
        }
        return defaultValue;
    }

    public int getInt(String envKey, String propKey, int defaultValue) {
        try {
            return Integer.parseInt(get(envKey, propKey, String.valueOf(defaultValue)));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public boolean getBool(String envKey, String propKey, boolean defaultValue) {
        String v = get(envKey, propKey, String.valueOf(defaultValue));
        return "true".equalsIgnoreCase(v) || "1".equals(v) || "yes".equalsIgnoreCase(v);
    }

    public String getEnv() { return env; }
    public boolean isProd() { return "prod".equals(env); }

    public String getHost() { return get("HOST", "server.host", "0.0.0.0"); }
    public int getPort() { return getInt("PORT", "server.port", 8080); }
    public int getThreadPoolSize() { return Math.max(2, getInt("THREAD_POOL_SIZE", "server.threads", 10)); }

    public String getPublicBaseUrl() {
        String url = get("PUBLIC_BASE_URL", "app.publicBaseUrl", "http://localhost:" + getPort());
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public Path getDataDir() { return Path.of(get("DATA_DIR", "app.dataDir", "data")).toAbsolutePath(); }
    public Path getUploadsDir() { return Path.of(get("UPLOADS_DIR", "app.uploadsDir", "uploads")).toAbsolutePath(); }
    public Path getPublicDir() { return Path.of(get("PUBLIC_DIR", "app.publicDir", "public")).toAbsolutePath(); }

    public boolean shouldSeedDemoData() {
        return !isProd() && getBool("SEED_DEMO_DATA", "app.seedDemoData", true);
    }

    public boolean allowDemoOtp() {
        return !isProd() && getBool("ALLOW_DEMO_OTP", "app.allowDemoOtp", true);
    }

    public boolean isCookieSecure() {
        return getBool("COOKIE_SECURE", "security.cookieSecure", isProd());
    }

    public int getMaxLoginAttempts() {
        return getInt("LOGIN_MAX_ATTEMPTS", "security.loginMaxAttempts", 5);
    }

    public int getLoginWindowMinutes() {
        return getInt("LOGIN_WINDOW_MINUTES", "security.loginWindowMinutes", 15);
    }

    public List<String> getInstitutionalDomains() {
        String raw = get("ALLOWED_EDU_DOMAINS", "auth.institutionalDomains", ".edu,.ac.in,.edu.in");
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public String getAdminEmail() { return get("ADMIN_EMAIL", "admin.email", ""); }
    public String getAdminPassword() { return get("ADMIN_PASSWORD", "admin.password", ""); }

    public String getEmailProvider() { return get("EMAIL_PROVIDER", "email.provider", "dev").toLowerCase(); }
    public String getEmailApiKey() { return get("EMAIL_API_KEY", "email.apiKey", ""); }
    public String getEmailFrom() { return get("EMAIL_FROM", "email.from", "no-reply@campusfind.local"); }
    public String getEmailApiUrl() { return get("EMAIL_API_URL", "email.apiUrl", "https://api.resend.com/emails"); }

    public String getStorageProvider() { return get("STORAGE_PROVIDER", "storage.provider", "local").toLowerCase(); }
    public String getCloudinaryCloudName() { return get("CLOUDINARY_CLOUD_NAME", "storage.cloudinary.cloudName", ""); }
    public String getCloudinaryApiKey() { return get("CLOUDINARY_API_KEY", "storage.cloudinary.apiKey", ""); }
    public String getCloudinaryApiSecret() { return get("CLOUDINARY_API_SECRET", "storage.cloudinary.apiSecret", ""); }
    public String getR2Endpoint() { return get("R2_ENDPOINT", "storage.r2.endpoint", ""); }
    public String getR2Bucket() { return get("R2_BUCKET", "storage.r2.bucket", ""); }
    public String getR2PublicUrl() { return get("R2_PUBLIC_URL", "storage.r2.publicUrl", ""); }

    public String getDatabaseUrl() { return get("DATABASE_URL", "db.url", ""); }
}
