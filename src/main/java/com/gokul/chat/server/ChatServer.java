package com.gokul.chat.server;

import com.gokul.chat.util.Database;
import com.gokul.chat.util.Log;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;

public class ChatServer {
    public static final int PORT = Integer.parseInt(
            System.getenv().getOrDefault("TCP_PORT", "5000"));
    public static final int WEB_PORT = resolveWebPort();
    private static final boolean ENABLE_TCP =
            !"false".equalsIgnoreCase(System.getenv().getOrDefault("ENABLE_TCP", "true"));

    private static final Logger logger = Log.get(ChatServer.class);
    private static final ChatHub HUB = new ChatHub();

    private static int resolveWebPort() {
        String webPort = System.getenv("WEB_PORT");
        if (webPort != null && !webPort.isBlank()) return Integer.parseInt(webPort.trim());
        String cloudPort = System.getenv("PORT");
        if (cloudPort != null && !cloudPort.isBlank()) return Integer.parseInt(cloudPort.trim());
        return 8080;
    }

    public static void main(String[] args) {
        logger.info("Starting chat server...");
        try {
            Database.getInstance().initialize();
        } catch (SQLException e) {
            logger.error("Failed to initialize database", e);
            return;
        }

        WebChatServer webServer = new WebChatServer(HUB, WEB_PORT);
        try {
            webServer.start();
        } catch (IOException e) {
            logger.error("Could not start web chat server on port {}", WEB_PORT, e);
            return;
        }

        if (!ENABLE_TCP || PORT == WEB_PORT) {
            logger.info("Running in web-only mode on http://0.0.0.0:{}", WEB_PORT);
            Runtime.getRuntime().addShutdownHook(new Thread(webServer::stop));
            try {
                Thread.currentThread().join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            return;
        }

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            logger.info("Chat server started on port {} (desktop) and http://localhost:{} (web)", PORT, WEB_PORT);
            while (true) {
                Socket socket = serverSocket.accept();
                ClientHandler handler = new ClientHandler(socket, HUB);
                new Thread(handler, "chat-client-" + socket.getPort()).start();
            }
        } catch (IOException e) {
            logger.error("Server stopped because of an I/O error", e);
        } finally {
            webServer.stop();
        }
    }
}
