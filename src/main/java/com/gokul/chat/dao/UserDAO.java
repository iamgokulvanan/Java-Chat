package com.gokul.chat.dao;

import com.gokul.chat.model.User;
import com.gokul.chat.util.Database;
import com.gokul.chat.util.PasswordUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class UserDAO {
    public record UserProfile(String username, String avatar, long lastSeen) {}

    public boolean register(String username, String password) throws SQLException {
        String sql = "INSERT INTO users(username, password_hash, last_seen) VALUES (?, ?, ?)";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, PasswordUtil.hash(password));
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (SQLIntegrityConstraintViolationException e) {
            return false;
        }
    }

    public User authenticate(String username, String password) throws SQLException {
        String sql = "SELECT id, username, password_hash FROM users WHERE username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && PasswordUtil.verify(password, rs.getString("password_hash"))) {
                    return new User(rs.getLong("id"), rs.getString("username"),
                            rs.getString("password_hash"));
                }
            }
        }
        return null;
    }

    public boolean updateAvatar(String username, String avatarDataUrl) throws SQLException {
        String sql = "UPDATE users SET avatar_data = ? WHERE username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            if (avatarDataUrl == null || avatarDataUrl.isBlank()) {
                ps.setNull(1, Types.LONGVARCHAR);
            } else {
                ps.setString(1, avatarDataUrl);
            }
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        }
    }

    public void updateLastSeen(String username, long epochMs) throws SQLException {
        String sql = "UPDATE users SET last_seen = ? WHERE username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, epochMs);
            ps.setString(2, username);
            ps.executeUpdate();
        }
    }

    public List<UserProfile> listProfiles() throws SQLException {
        String sql = "SELECT username, avatar_data, COALESCE(last_seen, 0) AS last_seen FROM users ORDER BY LOWER(username)";
        List<UserProfile> list = new ArrayList<>();
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String av = rs.getString("avatar_data");
                list.add(new UserProfile(
                        rs.getString("username"),
                        av == null ? "" : av,
                        rs.getLong("last_seen")
                ));
            }
        }
        return list;
    }
}
