package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO.ChatMessage;
import com.gokul.chat.dao.UserDAO;
import com.gokul.chat.util.Log;
import com.gokul.chat.util.Protocol;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public class ClientHandler implements Runnable, ChatSession {
    private static final Logger logger = Log.get(ClientHandler.class);
    private final Socket socket;
    private final ChatHub hub;
    private final UserDAO userDAO = new UserDAO();
    private PrintWriter out;
    private volatile String username;

    public ClientHandler(Socket socket, ChatHub hub) {
        this.socket = socket;
        this.hub = hub;
    }

    @Override public String getUsername() { return username; }

    @Override
    public void sendPresence(List<String> onlineUsers, Map<String, Long> lastSeenMap) {
        send("USERS|" + String.join(",", onlineUsers));
    }

    @Override
    public void sendMessage(ChatMessage msg) {
        String text = switch (msg.kind()) {
            case "voice" -> "[Voice message — open web app to play]";
            case "image" -> "[Image — open web app to view]";
            case "video" -> "[Video — open web app to play]";
            case "file" -> "[Document — open web app to download]";
            default -> msg.content();
        };
        if ("dm".equals(msg.convType())) {
            send("DM|" + msg.sender() + "|" + msg.recipient() + "|" + Protocol.encode(text));
        } else {
            send("CHAT|" + msg.sender() + "|" + Protocol.encode(text));
        }
    }

    @Override
    public void sendMessageEdited(ChatMessage msg) {
        // Desktop protocol renders fresh text notice for compatibility
        if ("dm".equals(msg.convType())) {
            send("DM|" + msg.sender() + "|" + msg.recipient() + "|" + Protocol.encode("(edited) " + msg.content()));
        }
    }

    @Override
    public void sendMessageDeleted(ChatMessage msg) {
        if ("dm".equals(msg.convType())) {
            send("SYSTEM|" + msg.sender() + " deleted a message.");
        }
    }

    @Override public void sendTyping(String convKey, String from, boolean typing) {}
    @Override public void sendReceipt(String convKey, String reader, String status, long timestamp) {}
    @Override public void sendGroupUpdated(GroupInfo group) {
        send("SYSTEM|Added to group: " + group.name());
    }

    @Override public void sendGroupDeleted(long groupId) {}
    @Override public void sendAvatarUpdated(String username, String avatarDataUrl) {}
    @Override public void sendUserRegistered(String username) {}

    @Override
    public void sendSystem(String text) {
        send("SYSTEM|" + text);
    }

    @Override
    public void run() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                socket.getInputStream(), StandardCharsets.UTF_8))) {
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(),
                    StandardCharsets.UTF_8), true);
            String line;
            while ((line = in.readLine()) != null) {
                String[] parts = line.split("\\|", 4);
                try {
                    if (parts[0].equals("REGISTER") && parts.length == 3) {
                        String name = Protocol.decode(parts[1]);
                        String pass = Protocol.decode(parts[2]);
                        if (!valid(name, pass)) {
                            send("ERR|Use a username (3-40 chars) and password (at least 6 chars).");
                            continue;
                        }
                        boolean created = userDAO.register(name, pass);
                        if (created) {
                            hub.notifyUserRegistered(name);
                            send("OK|Registration successful. Please log in.");
                        } else {
                            send("ERR|That username is already taken.");
                        }
                    } else if (parts[0].equals("LOGIN") && parts.length == 3) {
                        String name = Protocol.decode(parts[1]);
                        String pass = Protocol.decode(parts[2]);
                        if (userDAO.authenticate(name, pass) == null) {
                            send("ERR|Invalid username or password.");
                        } else {
                            username = name;
                            send("OK|Welcome, " + username + "!");
                            hub.join(this);
                            logger.info("{} logged in (desktop)", username);
                        }
                    } else if (parts[0].equals("DM") && parts.length == 3) {
                        if (username == null) { send("ERR|Please log in first."); continue; }
                        String to = Protocol.decode(parts[1]).trim();
                        String message = Protocol.decode(parts[2]).trim();
                        if (!to.isEmpty() && !message.isEmpty()) {
                            hub.sendDirectMessage(username, to, "text", message);
                        }
                    } else if (parts[0].equals("MSG") && parts.length == 2) {
                        send("ERR|Create or select a person/group in the web app to chat.");
                    } else if (parts[0].equals("QUIT")) {
                        break;
                    } else {
                        send("ERR|Unknown request.");
                    }
                } catch (IllegalArgumentException e) {
                    send("ERR|Invalid request format.");
                } catch (Exception e) {
                    logger.error("Could not process client request", e);
                    send("ERR|Server could not process your request.");
                }
            }
        } catch (IOException e) {
            logger.info("Client connection closed.");
        } finally {
            hub.leave(this);
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private boolean valid(String name, String pass) {
        return name != null && name.matches("[A-Za-z0-9_]{3,40}")
                && pass != null && pass.length() >= 6;
    }

    private synchronized void send(String message) {
        if (out != null) out.println(message);
    }
}
