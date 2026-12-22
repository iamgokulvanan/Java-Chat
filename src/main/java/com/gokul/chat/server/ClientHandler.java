package com.gokul.chat.server;

import com.gokul.chat.dao.UserDAO;
import com.gokul.chat.util.Log;
import com.gokul.chat.util.Protocol;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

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

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public void sendGroup(String from, String text) {
        send("CHAT|" + from + "|" + Protocol.encode(text));
    }

    @Override
    public void sendPrivate(String from, String to, String text) {
        send("DM|" + from + "|" + to + "|" + Protocol.encode(text));
    }

    @Override
    public void sendSystem(String text) {
        send("SYSTEM|" + text);
    }

    @Override
    public void sendUsers(List<String> onlineUsers) {
        send("USERS|" + String.join(",", onlineUsers));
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
                        send(created ? "OK|Registration successful. Please log in."
                                : "ERR|That username is already taken.");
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
                    } else if (parts[0].equals("MSG") && parts.length == 2) {
                        if (username == null) { send("ERR|Please log in first."); continue; }
                        String message = Protocol.decode(parts[1]).trim();
                        if (!message.isEmpty()) hub.broadcastGroup(username, message);
                    } else if (parts[0].equals("DM") && parts.length == 3) {
                        if (username == null) { send("ERR|Please log in first."); continue; }
                        String to = Protocol.decode(parts[1]).trim();
                        String message = Protocol.decode(parts[2]).trim();
                        if (!to.isEmpty() && !message.isEmpty()) {
                            boolean delivered = hub.sendPrivate(username, to, message);
                            if (!delivered) send("ERR|" + to + " is currently offline.");
                        }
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
