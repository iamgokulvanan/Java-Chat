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
        String createUsers = """
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT PRIMARY KEY AUTO_INCREMENT,
                    username VARCHAR(40) NOT NULL UNIQUE,
                    password_hash VARCHAR(256) NOT NULL,
                    avatar_data LONGTEXT,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;
        String createGroups = """
                CREATE TABLE IF NOT EXISTS chat_groups (
                    id BIGINT PRIMARY KEY AUTO_INCREMENT,
                    name VARCHAR(60) NOT NULL,
                    created_by VARCHAR(40) NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;
        String createGroupMembers = """
                CREATE TABLE IF NOT EXISTS group_members (
                    group_id BIGINT NOT NULL,
                    username VARCHAR(40) NOT NULL,
                    PRIMARY KEY (group_id, username)
                )
                """;
        String createMessages = """
                CREATE TABLE IF NOT EXISTS messages (
                    id VARCHAR(36) PRIMARY KEY,
                    conv_type VARCHAR(10) NOT NULL,
                    conv_key VARCHAR(120) NOT NULL,
                    sender VARCHAR(40) NOT NULL,
                    recipient VARCHAR(60) NOT NULL,
                    kind VARCHAR(10) NOT NULL,
                    content LONGTEXT NOT NULL,
                    edited BOOLEAN DEFAULT FALSE,
                    deleted BOOLEAN DEFAULT FALSE,
                    created_at BIGINT NOT NULL
                )
                """;
        try (Connection c = getConnection();
             Statement stmt = c.createStatement()) {
            stmt.execute(createUsers);
            // Idempotent migration for pre-existing users table without avatar_data.
            try {
                stmt.execute("ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_data LONGTEXT");
            } catch (SQLException ignored) {
                try { stmt.execute("ALTER TABLE users ADD COLUMN avatar_data LONGTEXT"); } catch (SQLException ignored2) {}
            }
            stmt.execute(createGroups);
            stmt.execute(createGroupMembers);
            stmt.execute(createMessages);
            try {
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_conv ON messages (conv_key, created_at)");
            } catch (SQLException ignored) {}
        }
        logger.info("Database ready ({}): {}", usingEmbeddedH2 ? "embedded H2 MySQL mode" : "external JDBC", url);
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
