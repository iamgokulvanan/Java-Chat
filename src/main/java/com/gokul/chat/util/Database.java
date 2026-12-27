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
            "jdbc:h2:file:./data/java_chat_app;MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=10000";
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

    public synchronized void initialize() throws SQLException {
        String createUsers = """
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT PRIMARY KEY AUTO_INCREMENT,
                    username VARCHAR(40) NOT NULL UNIQUE,
                    display_name VARCHAR(80),
                    email VARCHAR(160),
                    password_hash VARCHAR(256) NOT NULL,
                    avatar_data LONGTEXT,
                    last_seen BIGINT DEFAULT 0,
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
                    delivered_at BIGINT DEFAULT 0,
                    read_at BIGINT DEFAULT 0,
                    reply_to_id VARCHAR(36),
                    reply_sender VARCHAR(40),
                    reply_preview VARCHAR(240),
                    created_at BIGINT NOT NULL
                )
                """;
        String createSessions = """
                CREATE TABLE IF NOT EXISTS sessions (
                    token VARCHAR(128) PRIMARY KEY,
                    username VARCHAR(40) NOT NULL,
                    created_at BIGINT NOT NULL,
                    expires_at BIGINT NOT NULL
                )
                """;
        String createChatThemes = """
                CREATE TABLE IF NOT EXISTS chat_themes (
                    username VARCHAR(40) NOT NULL,
                    conv_key VARCHAR(120) NOT NULL,
                    theme_id VARCHAR(30) NOT NULL,
                    PRIMARY KEY (username, conv_key)
                )
                """;
        try (Connection c = getConnection();
             Statement stmt = c.createStatement()) {
            stmt.execute(createUsers);
            addColumnIfMissing(stmt, "users", "display_name", "VARCHAR(80)");
            addColumnIfMissing(stmt, "users", "email", "VARCHAR(160)");
            addColumnIfMissing(stmt, "users", "avatar_data", "LONGTEXT");
            addColumnIfMissing(stmt, "users", "last_seen", "BIGINT DEFAULT 0");
            try {
                stmt.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email ON users (email)");
            } catch (SQLException ignored) {}
            stmt.execute(createGroups);
            stmt.execute(createGroupMembers);
            stmt.execute(createMessages);
            addColumnIfMissing(stmt, "messages", "delivered_at", "BIGINT DEFAULT 0");
            addColumnIfMissing(stmt, "messages", "read_at", "BIGINT DEFAULT 0");
            addColumnIfMissing(stmt, "messages", "reply_to_id", "VARCHAR(36)");
            addColumnIfMissing(stmt, "messages", "reply_sender", "VARCHAR(40)");
            addColumnIfMissing(stmt, "messages", "reply_preview", "VARCHAR(240)");
            stmt.execute(createSessions);
            stmt.execute(createChatThemes);
            try {
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_messages_conv ON messages (conv_key, created_at)");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions (username)");
            } catch (SQLException ignored) {}
        }
        logger.info("Database ready ({}): {}", usingEmbeddedH2 ? "embedded H2 MySQL mode" : "external JDBC", url);
    }

    private static void addColumnIfMissing(Statement stmt, String table, String column, String definition) {
        try {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN IF NOT EXISTS " + column + " " + definition);
        } catch (SQLException ignored) {
            try {
                stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            } catch (SQLException ignored2) {}
        }
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
