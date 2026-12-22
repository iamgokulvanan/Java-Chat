package com.gokul.chat.dao;

import com.gokul.chat.util.Database;

import java.sql.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MessageDAO {
    public record ChatMessage(
            String id,
            String convType,   // "dm" or "group"
            String convKey,    // "dm:alice:bob" or "group:12"
            String sender,
            String recipient,  // peer username or groupId as string
            String kind,       // "text" or "voice"
            String content,
            boolean edited,
            boolean deleted,
            long createdAt
    ) {}

    public static String dmKey(String a, String b) {
        String x = a.toLowerCase();
        String y = b.toLowerCase();
        return x.compareTo(y) <= 0 ? ("dm:" + x + ":" + y) : ("dm:" + y + ":" + x);
    }

    public static String groupKey(long groupId) {
        return "group:" + groupId;
    }

    public void save(ChatMessage m) throws SQLException {
        String sql = """
                INSERT INTO messages(id, conv_type, conv_key, sender, recipient, kind, content, edited, deleted, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, m.id());
            ps.setString(2, m.convType());
            ps.setString(3, m.convKey());
            ps.setString(4, m.sender());
            ps.setString(5, m.recipient());
            ps.setString(6, m.kind());
            ps.setString(7, m.content());
            ps.setBoolean(8, m.edited());
            ps.setBoolean(9, m.deleted());
            ps.setLong(10, m.createdAt());
            ps.executeUpdate();
        }
    }

    public ChatMessage findById(String id) throws SQLException {
        String sql = """
                SELECT id, conv_type, conv_key, sender, recipient, kind, content, edited, deleted, created_at
                FROM messages WHERE id = ?
                """;
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return map(rs);
            }
        }
        return null;
    }

    public ChatMessage edit(String id, String sender, String newContent) throws SQLException {
        String sql = "UPDATE messages SET content = ?, edited = TRUE WHERE id = ? AND sender = ? AND deleted = FALSE AND kind = 'text'";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, newContent);
            ps.setString(2, id);
            ps.setString(3, sender);
            if (ps.executeUpdate() == 0) return null;
        }
        return findById(id);
    }

    public ChatMessage delete(String id, String sender) throws SQLException {
        String sql = "UPDATE messages SET content = '', deleted = TRUE WHERE id = ? AND sender = ? AND deleted = FALSE";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, sender);
            if (ps.executeUpdate() == 0) return null;
        }
        return findById(id);
    }

    public List<ChatMessage> getHistory(String convKey, int limit) throws SQLException {
        String sql = """
                SELECT id, conv_type, conv_key, sender, recipient, kind, content, edited, deleted, created_at
                FROM messages
                WHERE conv_key = ?
                ORDER BY created_at DESC
                LIMIT ?
                """;
        List<ChatMessage> list = new ArrayList<>();
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, convKey);
            ps.setInt(2, Math.max(1, Math.min(limit, 200)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(map(rs));
            }
        }
        Collections.reverse(list);
        return list;
    }

    private static ChatMessage map(ResultSet rs) throws SQLException {
        return new ChatMessage(
                rs.getString("id"),
                rs.getString("conv_type"),
                rs.getString("conv_key"),
                rs.getString("sender"),
                rs.getString("recipient"),
                rs.getString("kind"),
                rs.getString("content"),
                rs.getBoolean("edited"),
                rs.getBoolean("deleted"),
                rs.getLong("created_at")
        );
    }
}
