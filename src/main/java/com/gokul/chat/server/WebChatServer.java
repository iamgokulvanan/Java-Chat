package com.gokul.chat.server;

import com.gokul.chat.dao.GroupDAO;
import com.gokul.chat.dao.GroupDAO.GroupInfo;
import com.gokul.chat.dao.MessageDAO;
import com.gokul.chat.dao.MessageDAO.ChatMessage;
import com.gokul.chat.dao.UserDAO;
import com.gokul.chat.dao.UserDAO.UserProfile;
import com.gokul.chat.util.Log;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Built-in HTTP + SSE server supporting text, voice, emojis, avatars, edit/delete, DMs, and user-created groups. */
public final class WebChatServer {
    private static final Logger logger = Log.get(WebChatServer.class);
    private static final int MAX_BODY_BYTES = 3 * 1024 * 1024; // 3 MB limit for voice notes / avatars
    private static final int MAX_AVATAR_LEN = 350_000;
    private static final int MAX_VOICE_LEN = 2_400_000;

    private final ChatHub hub;
    private final UserDAO userDAO = new UserDAO();
    private final GroupDAO groupDAO = new GroupDAO();
    private final MessageDAO messageDAO = new MessageDAO();
    private final int port;
    private final Map<String, WebSession> tokens = new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeatExec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "web-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });
    private HttpServer server;

    public WebChatServer(ChatHub hub, int port) {
        this.hub = hub;
        this.port = port;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "web-http-worker");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handleIndex);
        server.createContext("/health", this::handleHealth);
        server.createContext("/api/register", this::handleRegister);
        server.createContext("/api/login", this::handleLogin);
        server.createContext("/api/bootstrap", this::handleBootstrap);
        server.createContext("/api/events", this::handleEvents);
        server.createContext("/api/messages", this::handleMessages);
        server.createContext("/api/send", this::handleSend);
        server.createContext("/api/edit", this::handleEdit);
        server.createContext("/api/delete", this::handleDelete);
        server.createContext("/api/typing", this::handleTyping);
        server.createContext("/api/read", this::handleRead);
        server.createContext("/api/groups", this::handleGroups);
        server.createContext("/api/groups/delete", this::handleDeleteGroup);
        server.createContext("/api/avatar", this::handleAvatar);
        server.createContext("/api/logout", this::handleLogout);
        server.start();

        heartbeatExec.scheduleAtFixedRate(this::sendHeartbeats, 15, 15, TimeUnit.SECONDS);
        logger.info("Web chat server started at http://localhost:{}", port);
    }

    public void stop() {
        heartbeatExec.shutdownNow();
        if (server != null) server.stop(0);
    }

    private void handleIndex(HttpExchange ex) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            sendCors(ex.getResponseHeaders());
            ex.sendResponseHeaders(204, -1);
            return;
        }
        String path = ex.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendJson(ex, 404, "{\"error\":\"Not found\"}");
            return;
        }
        try (InputStream is = WebChatServer.class.getResourceAsStream("/web/index.html")) {
            if (is == null) {
                sendJson(ex, 500, "{\"error\":\"Web UI resource missing\"}");
                return;
            }
            byte[] html = is.readAllBytes();
            Headers h = ex.getResponseHeaders();
            h.set("Content-Type", "text/html; charset=UTF-8");
            h.set("Cache-Control", "no-store");
            ex.sendResponseHeaders(200, html.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(html);
            }
        }
    }

    private void handleHealth(HttpExchange ex) throws IOException {
        sendJson(ex, 200, "{\"status\":\"ok\",\"online\":" + hub.getOnlineUsers().size() + "}");
    }

    private void handleRegister(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            String username = safeTrim(str(body, "username"));
            String password = str(body, "password");
            if (!username.matches("[A-Za-z0-9_]{3,40}") || password.length() < 6) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Use a username (3-40 letters, numbers or _) and password (at least 6 chars).\"}");
                return;
            }
            boolean created = userDAO.register(username, password);
            if (created) {
                hub.notifyUserRegistered(username);
                sendJson(ex, 200, "{\"ok\":true,\"message\":\"Registration successful. Please sign in.\"}");
            } else {
                sendJson(ex, 409, "{\"ok\":false,\"message\":\"That username is already taken.\"}");
            }
        } catch (Exception e) {
            logger.error("Web register error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Server could not register account.\"}");
        }
    }

    private void handleLogin(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            String username = safeTrim(str(body, "username"));
            String password = str(body, "password");
            if (userDAO.authenticate(username, password) == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Invalid username or password.\"}");
                return;
            }
            String token = UUID.randomUUID().toString();
            tokens.put(token, new WebSession(token, username));
            logger.info("{} logged in (web)", username);
            sendJson(ex, 200, "{\"ok\":true,\"token\":" + jsonStr(token)
                    + ",\"username\":" + jsonStr(username) + "}");
        } catch (Exception e) {
            logger.error("Web login error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Server could not sign in.\"}");
        }
    }

    private void handleBootstrap(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "GET")) return;
        WebSession session = authQuery(ex);
        if (session == null) {
            sendJson(ex, 401, "{\"ok\":false,\"message\":\"Invalid session.\"}");
            return;
        }
        try {
            Set<String> onlineSet = new HashSet<>(hub.getOnlineUsers());
            List<UserProfile> profiles = userDAO.listProfiles();
            List<GroupInfo> groups = groupDAO.getGroupsForUser(session.username);

            StringBuilder usersJson = new StringBuilder("[");
            for (int i = 0; i < profiles.size(); i++) {
                UserProfile p = profiles.get(i);
                if (i > 0) usersJson.append(',');
                usersJson.append("{\"username\":").append(jsonStr(p.username()))
                        .append(",\"avatar\":").append(jsonStr(p.avatar()))
                        .append(",\"online\":").append(onlineSet.contains(p.username()))
                        .append(",\"lastSeen\":").append(p.lastSeen())
                        .append('}');
            }
            usersJson.append(']');

            StringBuilder groupsJson = new StringBuilder("[");
            for (int i = 0; i < groups.size(); i++) {
                if (i > 0) groupsJson.append(',');
                groupsJson.append(groupJson(groups.get(i)));
            }
            groupsJson.append(']');

            sendJson(ex, 200, "{\"ok\":true,\"username\":" + jsonStr(session.username)
                    + ",\"users\":" + usersJson
                    + ",\"groups\":" + groupsJson + "}");
        } catch (Exception e) {
            logger.error("Bootstrap error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not load chat data.\"}");
        }
    }

    private void handleMessages(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "GET")) return;
        WebSession session = authQuery(ex);
        if (session == null) {
            sendJson(ex, 401, "{\"ok\":false,\"message\":\"Invalid session.\"}");
            return;
        }
        try {
            String query = ex.getRequestURI().getRawQuery();
            String type = safeTrim(queryParam(query, "type"));
            String target = safeTrim(queryParam(query, "target"));
            String convKey;
            if ("group".equals(type)) {
                long groupId = Long.parseLong(target);
                if (!groupDAO.isMember(groupId, session.username)) {
                    sendJson(ex, 403, "{\"ok\":false,\"message\":\"You are not a member of this group.\"}");
                    return;
                }
                convKey = MessageDAO.groupKey(groupId);
            } else if ("dm".equals(type) && !target.isEmpty()) {
                convKey = MessageDAO.dmKey(session.username, target);
            } else {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Invalid conversation.\"}");
                return;
            }
            List<ChatMessage> history = messageDAO.getHistory(convKey, 150);
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < history.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(messageJson(history.get(i)));
            }
            sb.append(']');
            sendJson(ex, 200, "{\"ok\":true,\"messages\":" + sb + "}");
        } catch (Exception e) {
            logger.error("Load messages error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not load messages.\"}");
        }
    }

    private void handleEvents(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "GET")) return;
        WebSession session = authQuery(ex);
        if (session == null) {
            sendJson(ex, 401, "{\"ok\":false,\"message\":\"Invalid or expired session.\"}");
            return;
        }
        Headers h = ex.getResponseHeaders();
        sendCors(h);
        h.set("Content-Type", "text/event-stream; charset=UTF-8");
        h.set("Cache-Control", "no-cache");
        h.set("Connection", "keep-alive");
        h.set("X-Accel-Buffering", "no");
        ex.sendResponseHeaders(200, 0);

        OutputStream out = ex.getResponseBody();
        session.attachStream(out);
        hub.join(session);
        try {
            session.awaitClose();
        } finally {
            hub.leave(session);
            session.detachStream();
            try { out.close(); } catch (IOException ignored) {}
        }
    }

    private void handleSend(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String type = safeTrim(str(body, "type"));
            String to = safeTrim(str(body, "to"));
            String kind = safeTrim(str(body, "kind"));
            if (kind.isEmpty()) kind = "text";
            String content = str(body, "text");

            if ("voice".equals(kind)) {
                if (content == null || !content.startsWith("data:audio/") || content.length() > MAX_VOICE_LEN) {
                    sendJson(ex, 400, "{\"ok\":false,\"message\":\"Invalid or oversized voice message.\"}");
                    return;
                }
            } else {
                kind = "text";
                content = safeTrim(content);
                if (content.isEmpty()) {
                    sendJson(ex, 400, "{\"ok\":false,\"message\":\"Message cannot be empty.\"}");
                    return;
                }
                if (content.length() > 4000) content = content.substring(0, 4000);
            }

            ChatMessage saved;
            if ("group".equals(type)) {
                long groupId = Long.parseLong(to);
                saved = hub.sendGroupMessage(session.username, groupId, kind, content);
                if (saved == null) {
                    sendJson(ex, 403, "{\"ok\":false,\"message\":\"You are not a member of this group.\"}");
                    return;
                }
            } else {
                if (to.isEmpty()) {
                    sendJson(ex, 400, "{\"ok\":false,\"message\":\"Select a person or group first.\"}");
                    return;
                }
                saved = hub.sendDirectMessage(session.username, to, kind, content);
            }
            sendJson(ex, 200, "{\"ok\":true,\"message\":" + messageJson(saved) + "}");
        } catch (Exception e) {
            logger.error("Web send error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not send message.\"}");
        }
    }

    private void handleEdit(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String id = safeTrim(str(body, "id"));
            String text = safeTrim(str(body, "text"));
            if (id.isEmpty() || text.isEmpty()) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Message text cannot be empty.\"}");
                return;
            }
            if (text.length() > 4000) text = text.substring(0, 4000);
            ChatMessage updated = hub.editMessage(session.username, id, text);
            if (updated == null) {
                sendJson(ex, 403, "{\"ok\":false,\"message\":\"Cannot edit this message.\"}");
                return;
            }
            sendJson(ex, 200, "{\"ok\":true,\"message\":" + messageJson(updated) + "}");
        } catch (Exception e) {
            logger.error("Web edit error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not edit message.\"}");
        }
    }

    private void handleDelete(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String id = safeTrim(str(body, "id"));
            ChatMessage updated = hub.deleteMessage(session.username, id);
            if (updated == null) {
                sendJson(ex, 403, "{\"ok\":false,\"message\":\"Cannot delete this message.\"}");
                return;
            }
            sendJson(ex, 200, "{\"ok\":true,\"message\":" + messageJson(updated) + "}");
        } catch (Exception e) {
            logger.error("Web delete error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not delete message.\"}");
        }
    }

    private void handleTyping(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) { sendJson(ex, 401, "{\"ok\":false}"); return; }
            String type = safeTrim(str(body, "type"));
            String to = safeTrim(str(body, "to"));
            boolean typing = "true".equalsIgnoreCase(str(body, "typing"));
            hub.notifyTyping(session.username, type, to, typing);
            sendJson(ex, 200, "{\"ok\":true}");
        } catch (Exception e) {
            sendJson(ex, 500, "{\"ok\":false}");
        }
    }

    private void handleRead(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) { sendJson(ex, 401, "{\"ok\":false}"); return; }
            String type = safeTrim(str(body, "type"));
            String target = safeTrim(str(body, "target"));
            int count = hub.markRead(session.username, type, target);
            sendJson(ex, 200, "{\"ok\":true,\"updated\":" + count + "}");
        } catch (Exception e) {
            sendJson(ex, 500, "{\"ok\":false}");
        }
    }

    private void handleGroups(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String name = safeTrim(str(body, "name"));
            if (name.length() < 2 || name.length() > 60) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Group name must be 2–60 characters.\"}");
                return;
            }
            List<String> members = strList(body, "members");
            GroupInfo group = groupDAO.createGroup(name, session.username, members);
            hub.notifyGroupCreated(group);
            sendJson(ex, 200, "{\"ok\":true,\"group\":" + groupJson(group) + "}");
        } catch (Exception e) {
            logger.error("Create group error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not create group.\"}");
        }
    }

    private void handleDeleteGroup(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            long groupId = Long.parseLong(safeTrim(str(body, "groupId")));
            List<String> former = groupDAO.getGroupMembers(groupId);
            boolean deleted = groupDAO.deleteGroupIfCreator(groupId, session.username);
            if (!deleted) {
                sendJson(ex, 403, "{\"ok\":false,\"message\":\"Only the group creator can delete this group.\"}");
                return;
            }
            hub.notifyGroupDeleted(groupId, former);
            sendJson(ex, 200, "{\"ok\":true}");
        } catch (Exception e) {
            logger.error("Delete group error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not delete group.\"}");
        }
    }

    private void handleAvatar(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            WebSession session = authToken(str(body, "token"));
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String avatar = safeTrim(str(body, "avatar"));
            if (!avatar.isEmpty() && (!avatar.startsWith("data:image/") || avatar.length() > MAX_AVATAR_LEN)) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Profile picture must be an image under 250 KB.\"}");
                return;
            }
            userDAO.updateAvatar(session.username, avatar);
            hub.notifyAvatarUpdated(session.username, avatar);
            sendJson(ex, 200, "{\"ok\":true,\"avatar\":" + jsonStr(avatar) + "}");
        } catch (Exception e) {
            logger.error("Avatar update error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not update profile picture.\"}");
        }
    }

    private void handleLogout(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, Object> body = parseJson(readBody(ex));
            String token = str(body, "token");
            if (!token.isEmpty()) {
                WebSession session = tokens.remove(token);
                if (session != null) {
                    hub.leave(session);
                    session.close();
                }
            }
        } catch (Exception ignored) {}
        sendJson(ex, 200, "{\"ok\":true}");
    }

    private WebSession authQuery(HttpExchange ex) {
        String token = queryParam(ex.getRequestURI().getRawQuery(), "token");
        return authToken(token);
    }

    private WebSession authToken(String token) {
        return (token == null || token.isBlank()) ? null : tokens.get(token);
    }

    private void sendHeartbeats() {
        for (WebSession s : tokens.values()) {
            if (!s.writeRaw(": ping\n\n")) {
                tokens.remove(s.token);
                hub.leave(s);
                s.close();
            }
        }
    }

    private boolean handlePreflight(HttpExchange ex, String expectedMethod) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            Headers h = ex.getResponseHeaders();
            sendCors(h);
            h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            h.set("Access-Control-Allow-Headers", "Content-Type");
            ex.sendResponseHeaders(204, -1);
            return true;
        }
        if (!expectedMethod.equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"ok\":false,\"message\":\"Method not allowed\"}");
            return true;
        }
        return false;
    }

    private static void sendCors(Headers h) {
        h.set("Access-Control-Allow-Origin", "*");
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        sendCors(h);
        h.set("Content-Type", "application/json; charset=UTF-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String readBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0, read;
            while ((read = is.read(buf)) != -1) {
                total += read;
                if (total > MAX_BODY_BYTES) throw new IOException("Request body too large");
                baos.write(buf, 0, read);
            }
            return baos.toString(StandardCharsets.UTF_8);
        }
    }

    private static String queryParam(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isBlank()) return null;
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
            if (key.equals(k)) {
                return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static String safeTrim(String s) { return s == null ? "" : s.trim(); }

    private static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v instanceof String s ? s : (v == null ? "" : String.valueOf(v));
    }

    private static List<String> strList(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) out.add(String.valueOf(item));
            }
            return out;
        }
        return Collections.emptyList();
    }

    private static String groupJson(GroupInfo g) {
        return "{\"id\":" + g.id()
                + ",\"name\":" + jsonStr(g.name())
                + ",\"createdBy\":" + jsonStr(g.createdBy())
                + ",\"members\":" + jsonArray(g.members()) + "}";
    }

    private static String messageJson(ChatMessage m) {
        return "{\"id\":" + jsonStr(m.id())
                + ",\"convType\":" + jsonStr(m.convType())
                + ",\"convKey\":" + jsonStr(m.convKey())
                + ",\"from\":" + jsonStr(m.sender())
                + ",\"to\":" + jsonStr(m.recipient())
                + ",\"kind\":" + jsonStr(m.kind())
                + ",\"text\":" + jsonStr(m.content())
                + ",\"edited\":" + m.edited()
                + ",\"deleted\":" + m.deleted()
                + ",\"deliveredAt\":" + m.deliveredAt()
                + ",\"readAt\":" + m.readAt()
                + ",\"createdAt\":" + m.createdAt() + "}";
    }

    private static String jsonStr(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    private static String jsonArray(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(jsonStr(items.get(i)));
        }
        return sb.append(']').toString();
    }

    /** Lightweight JSON parser supporting flat objects with string/number/boolean values and string arrays. */
    private static Map<String, Object> parseJson(String json) {
        Map<String, Object> map = new HashMap<>();
        if (json == null) return map;
        int i = 0, n = json.length();
        while (i < n && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= n || json.charAt(i) != '{') return map;
        i++;
        while (i < n) {
            while (i < n && Character.isWhitespace(json.charAt(i))) i++;
            if (i < n && json.charAt(i) == '}') break;
            if (i < n && json.charAt(i) == ',') { i++; continue; }
            int[] idx = {i};
            String key = readJsonString(json, idx);
            i = idx[0];
            while (i < n && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= n || json.charAt(i) != ':') break;
            i++;
            while (i < n && Character.isWhitespace(json.charAt(i))) i++;
            if (i < n && json.charAt(i) == '"') {
                idx[0] = i;
                map.put(key, readJsonString(json, idx));
                i = idx[0];
            } else if (i < n && json.charAt(i) == '[') {
                idx[0] = i;
                map.put(key, readJsonArray(json, idx));
                i = idx[0];
            } else {
                int start = i;
                while (i < n && json.charAt(i) != ',' && json.charAt(i) != '}') i++;
                String raw = json.substring(start, i).trim();
                map.put(key, "null".equals(raw) ? "" : raw);
            }
        }
        return map;
    }

    private static List<String> readJsonArray(String s, int[] idx) {
        List<String> list = new ArrayList<>();
        int i = idx[0], n = s.length();
        if (i >= n || s.charAt(i) != '[') return list;
        i++;
        while (i < n) {
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            if (i < n && s.charAt(i) == ']') { i++; break; }
            if (i < n && s.charAt(i) == ',') { i++; continue; }
            if (i < n && s.charAt(i) == '"') {
                int[] inner = {i};
                list.add(readJsonString(s, inner));
                i = inner[0];
            } else {
                int start = i;
                while (i < n && s.charAt(i) != ',' && s.charAt(i) != ']') i++;
                list.add(s.substring(start, i).trim());
            }
        }
        idx[0] = i;
        return list;
    }

    private static String readJsonString(String s, int[] idx) {
        int i = idx[0], n = s.length();
        if (i >= n || s.charAt(i) != '"') return "";
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < n) {
            char c = s.charAt(i++);
            if (c == '"') break;
            if (c == '\\' && i < n) {
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 <= n) {
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                    }
                    default -> sb.append(esc);
                }
            } else {
                sb.append(c);
            }
        }
        idx[0] = i;
        return sb.toString();
    }

    private final class WebSession implements ChatSession {
        final String token;
        final String username;
        private final CountDownLatch closed = new CountDownLatch(1);
        private volatile OutputStream stream;

        WebSession(String token, String username) {
            this.token = token;
            this.username = username;
        }

        void attachStream(OutputStream os) { this.stream = os; }
        void detachStream() { this.stream = null; }
        void close() { closed.countDown(); }
        void awaitClose() {
            try { closed.await(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }

        @Override public String getUsername() { return username; }

        @Override
        public void sendPresence(List<String> onlineUsers, Map<String, Long> lastSeenMap) {
            StringBuilder ls = new StringBuilder("{");
            int i = 0;
            for (Map.Entry<String, Long> e : lastSeenMap.entrySet()) {
                if (i++ > 0) ls.append(',');
                ls.append(jsonStr(e.getKey())).append(':').append(e.getValue() == null ? 0L : e.getValue());
            }
            ls.append('}');
            sendEvent("{\"type\":\"users\",\"users\":" + jsonArray(onlineUsers) + ",\"lastSeen\":" + ls + "}");
        }

        @Override
        public void sendTyping(String convKey, String from, boolean typing) {
            sendEvent("{\"type\":\"typing\",\"convKey\":" + jsonStr(convKey)
                    + ",\"from\":" + jsonStr(from) + ",\"typing\":" + typing + "}");
        }

        @Override
        public void sendReceipt(String convKey, String reader, String status, long timestamp) {
            sendEvent("{\"type\":\"receipt\",\"convKey\":" + jsonStr(convKey)
                    + ",\"reader\":" + jsonStr(reader)
                    + ",\"status\":" + jsonStr(status)
                    + ",\"timestamp\":" + timestamp + "}");
        }

        @Override
        public void sendMessage(ChatMessage msg) {
            sendEvent("{\"type\":\"message\",\"message\":" + messageJson(msg) + "}");
        }

        @Override
        public void sendMessageEdited(ChatMessage msg) {
            sendEvent("{\"type\":\"message_edit\",\"message\":" + messageJson(msg) + "}");
        }

        @Override
        public void sendMessageDeleted(ChatMessage msg) {
            sendEvent("{\"type\":\"message_delete\",\"message\":" + messageJson(msg) + "}");
        }

        @Override
        public void sendGroupUpdated(GroupInfo group) {
            sendEvent("{\"type\":\"group_update\",\"group\":" + groupJson(group) + "}");
        }

        @Override
        public void sendGroupDeleted(long groupId) {
            sendEvent("{\"type\":\"group_delete\",\"groupId\":" + groupId + "}");
        }

        @Override
        public void sendAvatarUpdated(String username, String avatarDataUrl) {
            sendEvent("{\"type\":\"avatar\",\"username\":" + jsonStr(username)
                    + ",\"avatar\":" + jsonStr(avatarDataUrl) + "}");
        }

        @Override
        public void sendUserRegistered(String username) {
            sendEvent("{\"type\":\"user_registered\",\"username\":" + jsonStr(username) + "}");
        }

        @Override
        public void sendSystem(String text) {
            sendEvent("{\"type\":\"system\",\"text\":" + jsonStr(text) + "}");
        }

        private void sendEvent(String jsonPayload) {
            if (!writeRaw("data: " + jsonPayload + "\n\n")) {
                tokens.remove(token);
                hub.leave(this);
                close();
            }
        }

        synchronized boolean writeRaw(String sse) {
            OutputStream os = this.stream;
            if (os == null) return true;
            try {
                os.write(sse.getBytes(StandardCharsets.UTF_8));
                os.flush();
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }
}
