package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO;
import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO;
import com.gokul.chat.dao.MessageDAO.ChatMessage;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe hub uniting web browser clients and TCP desktop clients with DB-backed groups, DMs, edits, deletes, voice, and avatars. */
public final class ChatHub {
    private final Set<ChatSession> sessions = ConcurrentHashMap.newKeySet();
    private final GroupDAO groupDAO = new GroupDAO();
    private final MessageDAO messageDAO = new MessageDAO();

    public void join(ChatSession session) {
        String user = session.getUsername();
        if (user == null || user.isBlank()) return;
        boolean alreadyOnline = hasUser(user);
        sessions.add(session);
        List<String> online = getOnlineUsers();
        broadcastUsers(online);
        if (!alreadyOnline) {
            broadcastSystem(user + " joined");
        }
    }

    public void leave(ChatSession session) {
        if (!sessions.remove(session)) return;
        String user = session.getUsername();
        if (user == null || user.isBlank()) return;
        boolean stillOnline = hasUser(user);
        List<String> online = getOnlineUsers();
        broadcastUsers(online);
        if (!stillOnline) {
            broadcastSystem(user + " left");
        }
    }

    public boolean hasUser(String username) {
        for (ChatSession s : sessions) {
            if (username.equals(s.getUsername())) return true;
        }
        return false;
    }

    public List<String> getOnlineUsers() {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (ChatSession s : sessions) {
            String u = s.getUsername();
            if (u != null && !u.isBlank()) names.add(u);
        }
        return Collections.unmodifiableList(new ArrayList<>(names));
    }

    public ChatMessage sendDirectMessage(String from, String to, String kind, String content) throws SQLException {
        String convKey = MessageDAO.dmKey(from, to);
        ChatMessage msg = new ChatMessage(
                UUID.randomUUID().toString(),
                "dm",
                convKey,
                from,
                to,
                kind,
                content,
                false,
                false,
                System.currentTimeMillis()
        );
        messageDAO.save(msg);
        deliverToUsers(Set.of(from, to), s -> s.sendMessage(msg));
        return msg;
    }

    public ChatMessage sendGroupMessage(String from, long groupId, String kind, String content) throws SQLException {
        if (!groupDAO.isMember(groupId, from)) return null;
        List<String> members = groupDAO.getGroupMembers(groupId);
        ChatMessage msg = new ChatMessage(
                UUID.randomUUID().toString(),
                "group",
                MessageDAO.groupKey(groupId),
                from,
                String.valueOf(groupId),
                kind,
                content,
                false,
                false,
                System.currentTimeMillis()
        );
        messageDAO.save(msg);
        deliverToUsers(new HashSet<>(members), s -> s.sendMessage(msg));
        return msg;
    }

    public ChatMessage editMessage(String sender, String msgId, String newText) throws SQLException {
        ChatMessage updated = messageDAO.edit(msgId, sender, newText);
        if (updated == null) return null;
        Set<String> recipients = resolveParticipants(updated);
        deliverToUsers(recipients, s -> s.sendMessageEdited(updated));
        return updated;
    }

    public ChatMessage deleteMessage(String sender, String msgId) throws SQLException {
        ChatMessage updated = messageDAO.delete(msgId, sender);
        if (updated == null) return null;
        Set<String> recipients = resolveParticipants(updated);
        deliverToUsers(recipients, s -> s.sendMessageDeleted(updated));
        return updated;
    }

    public void notifyGroupCreated(GroupInfo group) {
        deliverToUsers(new HashSet<>(group.members()), s -> s.sendGroupUpdated(group));
    }

    public void notifyGroupDeleted(long groupId, List<String> formerMembers) {
        deliverToUsers(new HashSet<>(formerMembers), s -> s.sendGroupDeleted(groupId));
    }

    public void notifyAvatarUpdated(String username, String avatarDataUrl) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendAvatarUpdated(username, avatarDataUrl);
        }
    }

    public void notifyUserRegistered(String username) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendUserRegistered(username);
        }
    }

    public void broadcastSystem(String text) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendSystem(text);
        }
    }

    private Set<String> resolveParticipants(ChatMessage msg) throws SQLException {
        if ("dm".equals(msg.convType())) {
            return Set.of(msg.sender(), msg.recipient());
        }
        long groupId = Long.parseLong(msg.recipient());
        return new HashSet<>(groupDAO.getGroupMembers(groupId));
    }

    private void deliverToUsers(Set<String> users, java.util.function.Consumer<ChatSession> action) {
        for (ChatSession s : sessions) {
            String u = s.getUsername();
            if (u != null && users.contains(u)) {
                action.accept(s);
            }
        }
    }

    private void broadcastUsers(List<String> online) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendUsers(online);
        }
    }
}
