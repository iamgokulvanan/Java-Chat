CREATE DATABASE IF NOT EXISTS java_chat_app;
USE java_chat_app;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(80),
    email VARCHAR(160),
    password_hash VARCHAR(256) NOT NULL,
    avatar_data LONGTEXT,
    last_seen BIGINT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX idx_users_email ON users (email);

CREATE TABLE IF NOT EXISTS chat_groups (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(60) NOT NULL,
    created_by VARCHAR(40) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS group_members (
    group_id BIGINT NOT NULL,
    username VARCHAR(40) NOT NULL,
    PRIMARY KEY (group_id, username)
);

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
);

CREATE INDEX idx_messages_conv ON messages (conv_key, created_at);

CREATE TABLE IF NOT EXISTS sessions (
    token VARCHAR(128) PRIMARY KEY,
    username VARCHAR(40) NOT NULL,
    created_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL
);

CREATE INDEX idx_sessions_user ON sessions (username);

CREATE TABLE IF NOT EXISTS chat_themes (
    username VARCHAR(40) NOT NULL,
    conv_key VARCHAR(120) NOT NULL,
    theme_id VARCHAR(30) NOT NULL,
    PRIMARY KEY (username, conv_key)
);
