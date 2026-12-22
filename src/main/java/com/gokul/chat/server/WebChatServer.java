package com.gokul.chat.server;

import com.gokul.chat.dao.UserDAO;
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

/** Built-in HTTP + SSE server so any browser (desktop or mobile) can chat with everyone in real time. */
public final class WebChatServer {
    private static final Logger logger = Log.get(WebChatServer.class);
    private final ChatHub hub;
    private final UserDAO userDAO = new UserDAO();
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
        server.createContext("/api/events", this::handleEvents);
        server.createContext("/api/send", this::handleSend);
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
            Map<String, String> body = parseJsonObject(readBody(ex));
            String username = safeTrim(body.get("username"));
            String password = body.getOrDefault("password", "");
            if (!username.matches("[A-Za-z0-9_]{3,40}") || password.length() < 6) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Use a username (3-40 letters, numbers or _) and password (at least 6 chars).\"}");
                return;
            }
            boolean created = userDAO.register(username, password);
            if (created) {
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
            Map<String, String> body = parseJsonObject(readBody(ex));
            String username = safeTrim(body.get("username"));
            String password = body.getOrDefault("password", "");
            if (userDAO.authenticate(username, password) == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Invalid username or password.\"}");
                return;
            }
            String token = UUID.randomUUID().toString();
            tokens.put(token, new WebSession(token, username));
            logger.info("{} logged in (web)", username);
            String json = "{\"ok\":true,\"token\":" + jsonStr(token)
                    + ",\"username\":" + jsonStr(username)
                    + ",\"users\":" + jsonArray(hub.getOnlineUsers()) + "}";
            sendJson(ex, 200, json);
        } catch (Exception e) {
            logger.error("Web login error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Server could not sign in.\"}");
        }
    }

    private void handleEvents(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "GET")) return;
        String token = queryParam(ex.getRequestURI().getRawQuery(), "token");
        WebSession session = token == null ? null : tokens.get(token);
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
            // Keep SSE connection alive until client disconnects or logs out.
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
            Map<String, String> body = parseJsonObject(readBody(ex));
            String token = body.get("token");
            WebSession session = token == null ? null : tokens.get(token);
            if (session == null) {
                sendJson(ex, 401, "{\"ok\":false,\"message\":\"Please sign in again.\"}");
                return;
            }
            String to = safeTrim(body.get("to"));
            String text = safeTrim(body.get("text"));
            if (text.isEmpty()) {
                sendJson(ex, 400, "{\"ok\":false,\"message\":\"Message cannot be empty.\"}");
                return;
            }
            if (to.isEmpty() || "#group".equals(to)) {
                hub.broadcastGroup(session.getUsername(), text);
                sendJson(ex, 200, "{\"ok\":true}");
            } else {
                boolean delivered = hub.sendPrivate(session.getUsername(), to, text);
                if (delivered) {
                    sendJson(ex, 200, "{\"ok\":true}");
                } else {
                    sendJson(ex, 404, "{\"ok\":false,\"message\":" + jsonStr(to + " is currently offline.") + "}");
                }
            }
        } catch (Exception e) {
            logger.error("Web send error", e);
            sendJson(ex, 500, "{\"ok\":false,\"message\":\"Could not send message.\"}");
        }
    }

    private void handleLogout(HttpExchange ex) throws IOException {
        if (handlePreflight(ex, "POST")) return;
        try {
            Map<String, String> body = parseJsonObject(readBody(ex));
            String token = body.get("token");
            if (token != null) {
                WebSession session = tokens.remove(token);
                if (session != null) {
                    hub.leave(session);
                    session.close();
                }
            }
        } catch (Exception ignored) {}
        sendJson(ex, 200, "{\"ok\":true}");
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
        try (InputStream is = ex.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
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

    private static String safeTrim(String s) {
        return s == null ? "" : s.trim();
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

    /** Lightweight flat JSON object parser supporting strings, escapes, and unicode escapes. */
    private static Map<String, String> parseJsonObject(String json) {
        Map<String, String> map = new HashMap<>();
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
                String val = readJsonString(json, idx);
                i = idx[0];
                map.put(key, val);
            } else {
                int start = i;
                while (i < n && json.charAt(i) != ',' && json.charAt(i) != '}') i++;
                String raw = json.substring(start, i).trim();
                map.put(key, "null".equals(raw) ? "" : raw);
            }
        }
        return map;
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

        @Override
        public String getUsername() { return username; }

        @Override
        public void sendGroup(String from, String text) {
            sendEvent("{\"type\":\"chat\",\"from\":" + jsonStr(from) + ",\"text\":" + jsonStr(text) + "}");
        }

        @Override
        public void sendPrivate(String from, String to, String text) {
            sendEvent("{\"type\":\"dm\",\"from\":" + jsonStr(from) + ",\"to\":" + jsonStr(to) + ",\"text\":" + jsonStr(text) + "}");
        }

        @Override
        public void sendSystem(String text) {
            sendEvent("{\"type\":\"system\",\"text\":" + jsonStr(text) + "}");
        }

        @Override
        public void sendUsers(List<String> onlineUsers) {
            sendEvent("{\"type\":\"users\",\"users\":" + jsonArray(onlineUsers) + "}");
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
            if (os == null) return true; // Waiting for initial SSE connection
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
