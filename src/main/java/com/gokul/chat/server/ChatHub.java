package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO;
import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO;
import com.gokul.chat.dao.MessageDAO.ChatMessage;
import com.gokul.chat.dao.UserDAO;
import com.gokul.chat.dao.UserDAO.UserProfile;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe hub uniting web browser clients and TCP desktop clients with live presence, typing, and receipts. */
public final class ChatHub {
    private final Set<ChatSession> sessions = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> lastSeenCache = new ConcurrentHashMap<>();
    private final UserDAO userDAO = new UserDAO();
    private final GroupDAO groupDAO = new GroupDAO();
    private final MessageDAO messageDAO = new MessageDAO();

    public void join(ChatSession session) {
        String user = session.getUsername();
        if (user == null || user.isBlank()) return;
        boolean alreadyOnline = hasUser(user);
        long now = System.currentTimeMillis();
        sessions.add(session);
        lastSeenCache.put(user, now);
        try { userDAO.updateLastSeen(user, now); } catch (SQLException ignored) {}

        // Mark any messages queued while this user was offline as delivered
        try {
            List<GroupInfo> myGroups = groupDAO.getGroupsForUser(user);
            List<Long> groupIds = new ArrayList<>();
            for (GroupInfo g : myGroups) groupIds.add(g.id());
            List<String> touched = messageDAO.markDeliveredForUser(user, groupIds, now);
            for (String convKey : touched) {
                broadcastReceiptForConvKey(convKey, user, "delivered", now);
            }
        } catch (SQLException ignored) {}

        broadcastPresence();
        if (!alreadyOnline) {
            broadcastSystem(user + " joined");
        }
    }

    public void leave(ChatSession session) {
        if (!sessions.remove(session)) return;
        String user = session.getUsername();
        if (user == null || user.isBlank()) return;
        boolean stillOnline = hasUser(user);
        if (!stillOnline) {
            long now = System.currentTimeMillis();
            lastSeenCache.put(user, now);
            try { userDAO.updateLastSeen(user, now); } catch (SQLException ignored) {}
            broadcastSystem(user + " left");
        }
        broadcastPresence();
    }

    public boolean hasUser(String username) {
        if (username == null || username.isBlank()) return false;
        for (ChatSession s : sessions) {
            if (username.equalsIgnoreCase(s.getUsername())) return true;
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
        return sendDirectMessage(from, to, kind, content, null, null, null);
    }

    public ChatMessage sendDirectMessage(String from, String to, String kind, String content,
                                         String replyToId, String replySender, String replyPreview) throws SQLException {
        long now = System.currentTimeMillis();
        long deliveredAt = hasUser(to) ? now : 0L;
        ChatMessage msg = new ChatMessage(
                UUID.randomUUID().toString(),
                "dm",
                MessageDAO.dmKey(from, to),
                from,
                to,
                kind,
                content,
                false,
                false,
                deliveredAt,
                0L,
                replyToId,
                replySender,
                replyPreview,
                now
        );
        messageDAO.save(msg);
        deliverToUsers(Set.of(from, to), s -> s.sendMessage(msg));
        return msg;
    }

    public ChatMessage sendGroupMessage(String from, long groupId, String kind, String content) throws SQLException {
        return sendGroupMessage(from, groupId, kind, content, null, null, null);
    }

    public ChatMessage sendGroupMessage(String from, long groupId, String kind, String content,
                                        String replyToId, String replySender, String replyPreview) throws SQLException {
        if (!groupDAO.isMember(groupId, from)) return null;
        List<String> members = groupDAO.getGroupMembers(groupId);
        long now = System.currentTimeMillis();
        boolean anyOtherOnline = false;
        for (String m : members) {
            if (!m.equalsIgnoreCase(from) && hasUser(m)) {
                anyOtherOnline = true;
                break;
            }
        }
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
                anyOtherOnline ? now : 0L,
                0L,
                replyToId,
                replySender,
                replyPreview,
                now
        );
        messageDAO.save(msg);
        deliverToUsers(new HashSet<>(members), s -> s.sendMessage(msg));
        return msg;
    }

    public ChatMessage editMessage(String sender, String msgId, String newText) throws SQLException {
        ChatMessage updated = messageDAO.edit(msgId, sender, newText);
        if (updated == null) return null;
        deliverToUsers(resolveParticipants(updated), s -> s.sendMessageEdited(updated));
        return updated;
    }

    public ChatMessage deleteMessage(String sender, String msgId) throws SQLException {
        ChatMessage updated = messageDAO.delete(msgId, sender);
        if (updated == null) return null;
        deliverToUsers(resolveParticipants(updated), s -> s.sendMessageDeleted(updated));
        return updated;
    }

    public void notifyTyping(String from, String convType, String target, boolean typing) throws SQLException {
        if ("group".equals(convType)) {
            long groupId = Long.parseLong(target);
            if (!groupDAO.isMember(groupId, from)) return;
            String convKey = MessageDAO.groupKey(groupId);
            Set<String> others = new HashSet<>();
            for (String m : groupDAO.getGroupMembers(groupId)) {
                if (!m.equalsIgnoreCase(from)) others.add(m);
            }
            deliverToUsers(others, s -> s.sendTyping(convKey, from, typing));
        } else if ("dm".equals(convType) && target != null && !target.isBlank()) {
            String convKey = MessageDAO.dmKey(from, target);
            deliverToUsers(Set.of(target), s -> s.sendTyping(convKey, from, typing));
        }
    }

    public int markRead(String reader, String convType, String target) throws SQLException {
        String convKey;
        Set<String> participants;
        if ("group".equals(convType)) {
            long groupId = Long.parseLong(target);
            if (!groupDAO.isMember(groupId, reader)) return 0;
            convKey = MessageDAO.groupKey(groupId);
            participants = new HashSet<>(groupDAO.getGroupMembers(groupId));
        } else if ("dm".equals(convType) && target != null && !target.isBlank()) {
            convKey = MessageDAO.dmKey(reader, target);
            participants = Set.of(reader, target);
        } else {
            return 0;
        }
        long now = System.currentTimeMillis();
        int updated = messageDAO.markRead(convKey, reader, now);
        if (updated > 0) {
            deliverToUsers(participants, s -> s.sendReceipt(convKey, reader, "read", now));
        }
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
        lastSeenCache.putIfAbsent(username, System.currentTimeMillis());
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendUserRegistered(username);
        }
    }

    public void broadcastSystem(String text) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendSystem(text);
        }
    }

    private void broadcastReceiptForConvKey(String convKey, String reader, String status, long timestamp) throws SQLException {
        if (convKey.startsWith("group:")) {
            long gid = Long.parseLong(convKey.substring(6));
            Set<String> members = new HashSet<>(groupDAO.getGroupMembers(gid));
            deliverToUsers(members, s -> s.sendReceipt(convKey, reader, status, timestamp));
        } else if (convKey.startsWith("dm:")) {
            for (ChatSession s : sessions) {
                String u = s.getUsername();
                if (u != null) {
                    String otherKey = MessageDAO.dmKey(reader, u);
                    if (convKey.equals(otherKey)) {
                        s.sendReceipt(convKey, reader, status, timestamp);
                    }
                }
            }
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
        Set<String> lowerTargets = new HashSet<>();
        for (String name : users) {
            if (name != null && !name.isBlank()) lowerTargets.add(name.toLowerCase(Locale.ROOT));
        }
        for (ChatSession s : sessions) {
            String u = s.getUsername();
            if (u != null && lowerTargets.contains(u.toLowerCase(Locale.ROOT))) {
                action.accept(s);
            }
        }
    }

    private void broadcastPresence() {
        List<String> online = getOnlineUsers();
        Map<String, Long> snapshot = new HashMap<>(lastSeenCache);
        try {
            for (UserProfile p : userDAO.listProfiles()) {
                snapshot.putIfAbsent(p.username(), p.lastSeen());
            }
        } catch (SQLException ignored) {}
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) s.sendPresence(online, snapshot);
        }
    }
}
