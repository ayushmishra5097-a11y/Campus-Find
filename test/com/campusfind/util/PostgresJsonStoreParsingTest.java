package com.campusfind.util;

import java.util.Properties;

public final class PostgresJsonStoreParsingTest {
    private PostgresJsonStoreParsingTest() {}

    public static int run() {
        int checks = 0;
        PostgresJsonStore.ParsedConnection parsed = PostgresJsonStore.parseConnectionString(
                "postgresql://camp%40us:s%40cr%3At%26with+plus@ep-example.neon.tech:6543/"
                        + "campus%20find?sslmode=require&channel_binding=require&connect_timeout=8"
        );
        checks += check(
                "jdbc:postgresql://ep-example.neon.tech:6543/campus%20find?sslmode=require"
                        .equals(parsed.jdbcUrl),
                "host, explicit port, encoded database path, and TLS mode must build the JDBC URL"
        );
        checks += check("campus find".equals(parsed.databaseName), "database name must be percent-decoded");

        Properties properties = parsed.properties;
        checks += check("camp@us".equals(properties.getProperty("user")), "encoded username must be decoded");
        checks += check(
                "s@cr:t&with+plus".equals(properties.getProperty("password")),
                "encoded password and literal plus must be preserved"
        );
        checks += check(
                "require".equals(properties.getProperty("channelBinding")),
                "Neon channel_binding must map to the JDBC channelBinding property"
        );
        checks += check("8".equals(properties.getProperty("connect_timeout")), "connection parameters must be parsed");

        PostgresJsonStore.ParsedConnection defaultPort = PostgresJsonStore.parseConnectionString(
                "postgres://demo:dummy@db.example/campus?channelBinding=prefer"
        );
        checks += check(
                "jdbc:postgresql://db.example:5432/campus?sslmode=require".equals(defaultPort.jdbcUrl),
                "missing port and TLS mode must default to PostgreSQL port 5432 and required TLS"
        );
        checks += check(
                "prefer".equals(defaultPort.properties.getProperty("channelBinding")),
                "camel-case channelBinding parameter must also be supported"
        );
        checks += check(
                !parsed.jdbcUrl.contains("camp@us") && !parsed.jdbcUrl.contains("s@cr"),
                "credentials must not be embedded in the JDBC URL"
        );

        boolean invalidPortRejected = false;
        try {
            PostgresJsonStore.parseConnectionString(
                    "postgresql://demo:dummy@db.example:not-a-port/campus?sslmode=require"
            );
        } catch (IllegalArgumentException e) {
            invalidPortRejected = true;
            checks += check(
                    !e.getMessage().contains("dummy") && !e.getMessage().contains("demo"),
                    "URL validation errors must not expose credentials"
            );
        }
        checks += check(invalidPortRejected, "invalid ports must be rejected");
        return checks;
    }

    private static int check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        return 1;
    }
}
