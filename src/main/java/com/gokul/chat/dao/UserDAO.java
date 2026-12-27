package com.gokul.chat.dao;

import com.gokul.chat.model.User;
import com.gokul.chat.util.Database;
import com.gokul.chat.util.PasswordUtil;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class UserDAO {
    public record UserProfile(String username, String avatar, long lastSeen) {}
    public record UserAccount(long id, String username, String displayName, String email) {}

    public boolean register(String username, String password) throws SQLException {
        String sql = "INSERT INTO users(username, display_name, password_hash, last_seen) VALUES (?, ?, ?, ?)";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, username);
            ps.setString(3, PasswordUtil.hash(password));
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
            return true;
        } catch (SQLIntegrityConstraintViolationException e) {
            return false;
        }
    }

    public boolean emailExists(String email) throws SQLException {
        String normalized = normalizeEmail(email);
        String sql = "SELECT 1 FROM users WHERE LOWER(email) = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, normalized);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Registers a new account with name, email, and securely hashed password using a single DB connection. */
    public UserAccount registerWithEmail(String name, String email, String password) throws SQLException {
        String cleanName = name.trim();
        String normalizedEmail = normalizeEmail(email);
        String passwordHash = PasswordUtil.hash(password);
        long now = System.currentTimeMillis();

        try (Connection c = Database.getInstance().getConnection()) {
            try (PreparedStatement chk = c.prepareStatement("SELECT 1 FROM users WHERE LOWER(email) = ?")) {
                chk.setString(1, normalizedEmail);
                try (ResultSet rs = chk.executeQuery()) {
                    if (rs.next()) return null;
                }
            }
            String username = generateUniqueUsername(c, cleanName, normalizedEmail);
            String sql = "INSERT INTO users(username, display_name, email, password_hash, last_seen) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, username);
                ps.setString(2, cleanName);
                ps.setString(3, normalizedEmail);
                ps.setString(4, passwordHash);
                ps.setLong(5, now);
                ps.executeUpdate();
                long id = 0;
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) id = keys.getLong(1);
                }
                return new UserAccount(id, username, cleanName, normalizedEmail);
            } catch (SQLIntegrityConstraintViolationException e) {
                return null;
            }
        }
    }

    /** Authenticates by email (primary) or legacy username so pre-existing accounts stay accessible. */
    public UserAccount authenticateByEmailOrUsername(String identifier, String password) throws SQLException {
        String clean = identifier.trim();
        String lower = clean.toLowerCase(Locale.ROOT);
        String sql = """
                SELECT id, username, COALESCE(display_name, username) AS display_name,
                       COALESCE(email, '') AS email, password_hash
                FROM users
                WHERE LOWER(email) = ? OR LOWER(username) = ?
                LIMIT 1
                """;
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, lower);
            ps.setString(2, lower);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && PasswordUtil.verify(password, rs.getString("password_hash"))) {
                    return new UserAccount(
                            rs.getLong("id"),
                            rs.getString("username"),
                            rs.getString("display_name"),
                            rs.getString("email")
                    );
                }
            }
        }
        return null;
    }

    public UserAccount findAccountByUsername(String username) throws SQLException {
        String sql = """
                SELECT id, username, COALESCE(display_name, username) AS display_name,
                       COALESCE(email, '') AS email
                FROM users WHERE username = ?
                """;
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new UserAccount(
                            rs.getLong("id"),
                            rs.getString("username"),
                            rs.getString("display_name"),
                            rs.getString("email")
                    );
                }
            }
        }
        return null;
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

    public void setChatTheme(String username, String convKey, String themeId) throws SQLException {
        try (Connection c = Database.getInstance().getConnection()) {
            try (PreparedStatement del = c.prepareStatement(
                    "DELETE FROM chat_themes WHERE username = ? AND conv_key = ?")) {
                del.setString(1, username);
                del.setString(2, convKey);
                del.executeUpdate();
            }
            if (themeId != null && !themeId.isBlank() && !"classic".equals(themeId)) {
                try (PreparedStatement ins = c.prepareStatement(
                        "INSERT INTO chat_themes(username, conv_key, theme_id) VALUES (?, ?, ?)")) {
                    ins.setString(1, username);
                    ins.setString(2, convKey);
                    ins.setString(3, themeId);
                    ins.executeUpdate();
                }
            }
        }
    }

    public Map<String, String> getChatThemes(String username) throws SQLException {
        Map<String, String> map = new HashMap<>();
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT conv_key, theme_id FROM chat_themes WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) map.put(rs.getString(1), rs.getString(2));
            }
        }
        return map;
    }

    public boolean updateDisplayName(String username, String displayName) throws SQLException {
        String sql = "UPDATE users SET display_name = ? WHERE username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, displayName.trim());
            ps.setString(2, username);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean changePassword(String username, String currentPassword, String newPassword) throws SQLException {
        String selectSql = "SELECT password_hash FROM users WHERE username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(selectSql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                if (!PasswordUtil.verify(currentPassword, rs.getString("password_hash"))) {
                    return false;
                }
            }
            try (PreparedStatement upd = c.prepareStatement("UPDATE users SET password_hash = ? WHERE username = ?")) {
                upd.setString(1, PasswordUtil.hash(newPassword));
                upd.setString(2, username);
                return upd.executeUpdate() > 0;
            }
        }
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

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String generateUniqueUsername(Connection c, String name, String email) throws SQLException {
        String base = name.replaceAll("[^A-Za-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (base.length() < 3) {
            int at = email.indexOf('@');
            String prefix = at > 0 ? email.substring(0, at) : "user";
            base = prefix.replaceAll("[^A-Za-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        }
        if (base.length() < 3) base = "user";
        if (base.length() > 32) base = base.substring(0, 32);

        String candidate = base;
        int suffix = 2;
        while (usernameExists(c, candidate)) {
            candidate = base + suffix++;
        }
        return candidate;
    }

    private static boolean usernameExists(Connection c, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM users WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
