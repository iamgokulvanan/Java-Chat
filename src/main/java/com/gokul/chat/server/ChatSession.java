package com.gokul.chat.server;

import java.util.List;

/** Common interface for connected chat users (TCP Swing clients and web browser SSE clients). */
public interface ChatSession {
    String getUsername();
    void sendGroup(String from, String text);
    void sendPrivate(String from, String to, String text);
    void sendSystem(String text);
    void sendUsers(List<String> onlineUsers);
}
