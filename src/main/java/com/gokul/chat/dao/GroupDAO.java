package com.gokul.chat.dao;

import com.gokul.chat.util.Database;

import java.sql.*;
import java.util.*;

public class GroupDAO {
    public record GroupInfo(long id, String name, String createdBy, List<String> members) {}

    public GroupInfo createGroup(String name, String creator, Collection<String> requestedMembers) throws SQLException {
        Set<String> memberSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        memberSet.add(creator);
        if (requestedMembers != null) {
            for (String m : requestedMembers) {
                if (m != null && !m.isBlank()) memberSet.add(m.trim());
            }
        }
        String insertGroup = "INSERT INTO chat_groups(name, created_by) VALUES (?, ?)";
        String insertMember = "INSERT INTO group_members(group_id, username) VALUES (?, ?)";
        try (Connection c = Database.getInstance().getConnection()) {
            c.setAutoCommit(false);
            try {
                long groupId;
                try (PreparedStatement ps = c.prepareStatement(insertGroup, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, name);
                    ps.setString(2, creator);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Could not obtain group ID");
                        groupId = keys.getLong(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(insertMember)) {
                    for (String m : memberSet) {
                        ps.setLong(1, groupId);
                        ps.setString(2, m);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
                return new GroupInfo(groupId, name, creator, new ArrayList<>(memberSet));
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    public List<GroupInfo> getGroupsForUser(String username) throws SQLException {
        String sql = """
                SELECT g.id, g.name, g.created_by
                FROM chat_groups g
                INNER JOIN group_members gm ON gm.group_id = g.id
                WHERE gm.username = ?
                ORDER BY g.id ASC
                """;
        List<GroupInfo> groups = new ArrayList<>();
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    String name = rs.getString("name");
                    String creator = rs.getString("created_by");
                    groups.add(new GroupInfo(id, name, creator, getGroupMembers(c, id)));
                }
            }
        }
        return groups;
    }

    public List<String> getGroupMembers(long groupId) throws SQLException {
        try (Connection c = Database.getInstance().getConnection()) {
            return getGroupMembers(c, groupId);
        }
    }

    private List<String> getGroupMembers(Connection c, long groupId) throws SQLException {
        String sql = "SELECT username FROM group_members WHERE group_id = ? ORDER BY LOWER(username)";
        List<String> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(rs.getString("username"));
            }
        }
        return list;
    }

    public boolean isMember(long groupId, String username) throws SQLException {
        String sql = "SELECT 1 FROM group_members WHERE group_id = ? AND username = ?";
        try (Connection c = Database.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setString(2, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean deleteGroupIfCreator(long groupId, String username) throws SQLException {
        try (Connection c = Database.getInstance().getConnection()) {
            c.setAutoCommit(false);
            try {
                int removed;
                try (PreparedStatement ps = c.prepareStatement(
                        "DELETE FROM chat_groups WHERE id = ? AND created_by = ?")) {
                    ps.setLong(1, groupId);
                    ps.setString(2, username);
                    removed = ps.executeUpdate();
                }
                if (removed == 0) {
                    c.rollback();
                    return false;
                }
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM group_members WHERE group_id = ?")) {
                    ps.setLong(1, groupId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM messages WHERE conv_key = ?")) {
                    ps.setString(1, MessageDAO.groupKey(groupId));
                    ps.executeUpdate();
                }
                c.commit();
                return true;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }
}
