package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO.ChatMessage;

import java.util.List;

/** Common interface for connected chat users (TCP desktop clients and web browser SSE clients). */
public interface ChatSession {
    String getUsername();
    void sendUsers(List<String> onlineUsers);
    void sendMessage(ChatMessage msg);
    void sendMessageEdited(ChatMessage msg);
    void sendMessageDeleted(ChatMessage msg);
    void sendGroupUpdated(GroupInfo group);
    void sendGroupDeleted(long groupId);
    void sendAvatarUpdated(String username, String avatarDataUrl);
    void sendUserRegistered(String username);
    void sendSystem(String text);
}
