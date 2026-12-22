package com.gokul.chat.util;

import org.apache.logging.log4j.Logger;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Singleton design pattern: one shared configuration/provider for DB connections. */
public final class Database {
    private static final Logger logger = Log.get(Database.class);
    private static final String DEFAULT_H2_URL =
            "jdbc:h2:file:./data/java_chat_app;MODE=MySQL;DATABASE_TO_LOWER=TRUE";
    private static final Database INSTANCE = new Database();

    private final String url;
    private final String user;
    private final String password;
    private final boolean usingEmbeddedH2;

    private Database() {
        String envUrl = System.getenv("DB_URL");
        if (envUrl != null && !envUrl.isBlank()) {
            this.url = envUrl.trim();
            this.user = System.getenv().getOrDefault("DB_USER", "root");
            this.password = System.getenv().getOrDefault("DB_PASSWORD", "");
            this.usingEmbeddedH2 = this.url.startsWith("jdbc:h2:");
        } else {
            this.url = DEFAULT_H2_URL;
            this.user = System.getenv().getOrDefault("DB_USER", "sa");
            this.password = System.getenv().getOrDefault("DB_PASSWORD", "");
            this.usingEmbeddedH2 = true;
        }
    }

    public static Database getInstance() { return INSTANCE; }

    public String getUrl() { return url; }

    public boolean isUsingEmbeddedH2() { return usingEmbeddedH2; }

    public void initialize() throws SQLException {
        String createUsersTable = """
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT PRIMARY KEY AUTO_INCREMENT,
                    username VARCHAR(40) NOT NULL UNIQUE,
                    password_hash VARCHAR(256) NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;
        try (Connection c = getConnection();
             Statement stmt = c.createStatement()) {
            stmt.execute(createUsersTable);
        }
        logger.info("Database ready ({}): {}", usingEmbeddedH2 ? "embedded H2 MySQL mode" : "external JDBC", url);
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
