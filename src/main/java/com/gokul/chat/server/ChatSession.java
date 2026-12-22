package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO.ChatMessage;

import java.util.List;
import java.util.Map;

/** Common interface for connected chat users (TCP desktop clients and web browser SSE clients). */
public interface ChatSession {
    String getUsername();
    void sendPresence(List<String> onlineUsers, Map<String, Long> lastSeenMap);
    void sendMessage(ChatMessage msg);
    void sendMessageEdited(ChatMessage msg);
    void sendMessageDeleted(ChatMessage msg);
    void sendTyping(String convKey, String from, boolean typing);
    void sendReceipt(String convKey, String reader, String status, long timestamp);
    void sendGroupUpdated(GroupInfo group);
    void sendGroupDeleted(long groupId);
    void sendAvatarUpdated(String username, String avatarDataUrl);
    void sendUserRegistered(String username);
    void sendSystem(String text);
}
