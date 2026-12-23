package com.gokul.chat.dao;

import com.gokul.chat.util.Database;

import java.security.SecureRandom;
import java.sql.*;
import java.util.Base64;

/** Persistent DB-backed authentication sessions with expiration and cryptographically random tokens. */
public class SessionDAO {
    public static final long SESSION_DURATION_MS = 30L * 24 * 60 * 60 * 1000; // 30 days
    private static final SecureRandom RANDOM = new SecureRandom();

    public record SessionInfo(String token, String username, long createdAt, long expiresAt) {}

    public SessionInfo createSession(String username) throws SQLException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now = System.currentTimeMillis();
        long expiresAt = now + SESSION_DURATION_MS;
        String sql = "INSERT INTO sessions(token, username, created_at, expires_at) VALUES (?, ?, ?, ?)";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, token);
            ps.setString(2, username);
            ps.setLong(3, now);
            ps.setLong(4, expiresAt);
            ps.executeUpdate();
        }
        return new SessionInfo(token, username, now, expiresAt);
    }

    public SessionInfo findValidSession(String token) throws SQLException {
        if (token == null || token.isBlank()) return null;
        String sql = "SELECT token, username, created_at, expires_at FROM sessions WHERE token = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, token);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                long expiresAt = rs.getLong("expires_at");
                if (expiresAt <= System.currentTimeMillis()) {
                    deleteSession(token);
                    return null;
                }
                return new SessionInfo(
                        rs.getString("token"),
                        rs.getString("username"),
                        rs.getLong("created_at"),
                        expiresAt
                );
            }
        }
    }

    public void deleteSession(String token) throws SQLException {
        if (token == null || token.isBlank()) return;
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM sessions WHERE token = ?")) {
            ps.setString(1, token);
            ps.executeUpdate();
        }
    }

    public int purgeExpired() throws SQLException {
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM sessions WHERE expires_at <= ?")) {
            ps.setLong(1, System.currentTimeMillis());
            return ps.executeUpdate();
        }
    }
}
