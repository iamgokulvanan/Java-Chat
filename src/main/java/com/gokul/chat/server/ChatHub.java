package com.gokul.chat.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe hub connecting both TCP desktop clients and web browser clients. */
public final class ChatHub {
    private final Set<ChatSession> sessions = ConcurrentHashMap.newKeySet();

    public void join(ChatSession session) {
        String user = session.getUsername();
        if (user == null || user.isBlank()) return;
        boolean alreadyOnline = hasUser(user);
        sessions.add(session);
        List<String> online = getOnlineUsers();
        broadcastUsers(online);
        if (!alreadyOnline) {
            broadcastSystem(user + " joined the chat.");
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
            broadcastSystem(user + " left the chat.");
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

    public void broadcastGroup(String from, String text) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) {
                s.sendGroup(from, text);
            }
        }
    }

    /** Sends a private 1-to-1 message to both recipient and sender sessions. Returns false if recipient is offline. */
    public boolean sendPrivate(String from, String to, String text) {
        if (to == null || to.isBlank()) return false;
        boolean recipientOnline = false;
        for (ChatSession s : sessions) {
            String u = s.getUsername();
            if (to.equals(u)) {
                recipientOnline = true;
                break;
            }
        }
        if (!recipientOnline) return false;
        for (ChatSession s : sessions) {
            String u = s.getUsername();
            if (to.equals(u) || (from.equals(u) && !from.equals(to))) {
                s.sendPrivate(from, to, text);
            }
        }
        return true;
    }

    public void broadcastSystem(String text) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) {
                s.sendSystem(text);
            }
        }
    }

    private void broadcastUsers(List<String> online) {
        for (ChatSession s : sessions) {
            if (s.getUsername() != null) {
                s.sendUsers(online);
            }
        }
    }
}
