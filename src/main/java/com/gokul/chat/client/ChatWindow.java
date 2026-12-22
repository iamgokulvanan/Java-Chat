package com.gokul.chat.client;

import com.gokul.chat.util.Protocol;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.*;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

import static com.gokul.chat.client.UITheme.*;

public class ChatWindow extends JFrame {
    private static final String VIEW_AUTH = "AUTH";
    private static final String VIEW_CHAT = "CHAT";
    private static final String GROUP_KEY = "#group";
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final String serverLabel;

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel rootCards = new JPanel(cardLayout);

    // Auth view state
    private boolean registerMode = false;
    private RoundedButton loginTab;
    private RoundedButton registerTab;
    private JLabel authTitleLabel;
    private RoundedButton authSubmitBtn;
    private ModernTextField usernameField;
    private ModernPasswordField passwordField;
    private RoundedPanel authBanner;
    private JLabel authBannerLabel;

    // Chat view state
    private JPanel sidebarList;
    private JLabel sidebarConnLabel;
    private StatusDot sidebarConnDot;
    private JPanel sidebarMeArea;

    private JPanel headerAvatarHolder;
    private JLabel headerTitleLabel;
    private JLabel headerStatusLabel;
    private StatusDot headerStatusDot;

    private JPanel messageList;
    private JScrollPane messageScroll;
    private ModernTextField messageField;
    private RoundedButton sendButton;

    private volatile String currentUser;
    private volatile boolean closing = false;
    private boolean disconnected = false;

    private String activeChat = GROUP_KEY;
    private final List<String> onlineUsers = new ArrayList<>();
    private final Set<String> knownPeople = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, List<ChatEntry>> conversations = new LinkedHashMap<>();
    private final Map<String, Integer> unread = new HashMap<>();

    private record ChatEntry(String kind, String from, String text, String time) {}

    public ChatWindow(Socket socket, BufferedReader in, PrintWriter out) {
        this(socket, in, out, socket.getInetAddress().getHostAddress() + ":" + socket.getPort());
    }

    public ChatWindow(Socket socket, BufferedReader in, PrintWriter out, String serverLabel) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.serverLabel = serverLabel;
        conversations.put(GROUP_KEY, new ArrayList<>());

        setTitle("Java Chat Application");
        setSize(960, 620);
        setMinimumSize(new Dimension(680, 460));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closeConnection();
                dispose();
            }
        });

        rootCards.add(buildAuthView(), VIEW_AUTH);
        rootCards.add(buildChatView(), VIEW_CHAT);
        setContentPane(rootCards);
        cardLayout.show(rootCards, VIEW_AUTH);
        setVisible(true);
        SwingUtilities.invokeLater(() -> usernameField.requestFocusInWindow());
    }

    private JPanel buildAuthView() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setBackground(BG_APP);
        wrapper.setBorder(new EmptyBorder(24, 24, 24, 24));

        RoundedPanel card = new RoundedPanel(20, BG_SURFACE, BORDER);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(32, 34, 32, 34));
        card.setPreferredSize(new Dimension(410, 470));

        JPanel brandRow = new JPanel(new BorderLayout(12, 0));
        brandRow.setOpaque(false);
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        brandRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        brandRow.add(new BrandIcon(44), BorderLayout.WEST);

        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        authTitleLabel = new JLabel("Welcome back");
        authTitleLabel.setFont(FONT_TITLE);
        authTitleLabel.setForeground(TEXT_DARK);
        JLabel authSubtitleLabel = new JLabel("Connected to " + serverLabel);
        authSubtitleLabel.setFont(FONT_SMALL);
        authSubtitleLabel.setForeground(TEXT_MUTED);
        brandText.add(authTitleLabel);
        brandText.add(authSubtitleLabel);
        brandRow.add(brandText, BorderLayout.CENTER);
        card.add(brandRow);
        card.add(Box.createVerticalStrut(22));

        RoundedPanel toggle = new RoundedPanel(10, BG_TOGGLE, BORDER);
        toggle.setLayout(new GridLayout(1, 2, 4, 0));
        toggle.setBorder(new EmptyBorder(4, 4, 4, 4));
        toggle.setAlignmentX(Component.LEFT_ALIGNMENT);
        toggle.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        loginTab = new RoundedButton("Sign In", BG_SURFACE, BG_SURFACE, TEXT_DARK, 8);
        loginTab.setFont(FONT_SMALL_BOLD);
        loginTab.setBorder(new EmptyBorder(6, 10, 6, 10));
        registerTab = new RoundedButton("Create Account", BG_TOGGLE, BG_SYSTEM_PILL, TEXT_MUTED, 8);
        registerTab.setFont(FONT_SMALL_BOLD);
        registerTab.setBorder(new EmptyBorder(6, 10, 6, 10));
        loginTab.addActionListener(e -> setAuthMode(false));
        registerTab.addActionListener(e -> setAuthMode(true));

        toggle.add(loginTab);
        toggle.add(registerTab);
        card.add(toggle);
        card.add(Box.createVerticalStrut(18));

        authBanner = new RoundedPanel(8, ERROR_BG, null);
        authBanner.setLayout(new BorderLayout());
        authBanner.setBorder(new EmptyBorder(9, 12, 9, 12));
        authBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        authBanner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        authBannerLabel = new JLabel();
        authBannerLabel.setFont(FONT_SMALL);
        authBannerLabel.setForeground(ERROR_FG);
        authBanner.add(authBannerLabel, BorderLayout.CENTER);
        authBanner.setVisible(false);
        card.add(authBanner);
        card.add(Box.createVerticalStrut(10));

        JLabel userLabel = label("Username");
        usernameField = new ModernTextField("", "3–40 letters, numbers, or _");
        usernameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        usernameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        JLabel passLabel = label("Password");
        passwordField = new ModernPasswordField("At least 6 characters");
        passwordField.setAlignmentX(Component.LEFT_ALIGNMENT);
        passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        JCheckBox showPass = new JCheckBox("Show password");
        showPass.setOpaque(false);
        showPass.setFocusPainted(false);
        showPass.setFont(FONT_SMALL);
        showPass.setForeground(TEXT_MUTED);
        showPass.setAlignmentX(Component.LEFT_ALIGNMENT);
        char defaultEcho = passwordField.getEchoChar();
        showPass.addActionListener(e ->
                passwordField.setEchoChar(showPass.isSelected() ? (char) 0 : defaultEcho));

        authSubmitBtn = new RoundedButton("Sign In", PRIMARY, PRIMARY_HOVER, Color.WHITE, 10);
        authSubmitBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        authSubmitBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        authSubmitBtn.addActionListener(e -> submitAuth());

        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> submitAuth());

        card.add(userLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(usernameField);
        card.add(Box.createVerticalStrut(14));
        card.add(passLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(passwordField);
        card.add(Box.createVerticalStrut(8));
        card.add(showPass);
        card.add(Box.createVerticalGlue());
        card.add(Box.createVerticalStrut(14));
        card.add(authSubmitBtn);

        wrapper.add(card);
        return wrapper;
    }

    private void setAuthMode(boolean register) {
        this.registerMode = register;
        authBanner.setVisible(false);
        if (register) {
            authTitleLabel.setText("Create account");
            authSubmitBtn.setText("Create Account");
            registerTab.setColors(BG_SURFACE, BG_SURFACE, TEXT_DARK);
            loginTab.setColors(BG_TOGGLE, BG_SYSTEM_PILL, TEXT_MUTED);
        } else {
            authTitleLabel.setText("Welcome back");
            authSubmitBtn.setText("Sign In");
            loginTab.setColors(BG_SURFACE, BG_SURFACE, TEXT_DARK);
            registerTab.setColors(BG_TOGGLE, BG_SYSTEM_PILL, TEXT_MUTED);
        }
        usernameField.requestFocusInWindow();
    }

    private void submitAuth() {
        String user = usernameField.getText().trim();
        String pass = new String(passwordField.getPassword());
        if (user.isEmpty() || pass.isEmpty()) {
            showAuthBanner("Please enter both a username and password.", false);
            return;
        }
        final boolean isRegister = registerMode;
        final String command = isRegister ? "REGISTER" : "LOGIN";

        authBanner.setVisible(false);
        authSubmitBtn.setEnabled(false);
        authSubmitBtn.setText(isRegister ? "Creating account..." : "Signing in...");

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                out.println(command + "|" + Protocol.encode(user) + "|" + Protocol.encode(pass));
                String response = in.readLine();
                if (response == null) throw new IOException("Server disconnected.");
                return response;
            }

            @Override
            protected void done() {
                authSubmitBtn.setEnabled(true);
                authSubmitBtn.setText(registerMode ? "Create Account" : "Sign In");
                try {
                    String response = get();
                    if (response.startsWith("OK|")) {
                        String msg = response.substring(3);
                        if (isRegister) {
                            passwordField.setText("");
                            setAuthMode(false);
                            showAuthBanner(msg, true);
                            passwordField.requestFocusInWindow();
                        } else {
                            enterChatRoom(user);
                        }
                    } else {
                        String err = response.startsWith("ERR|") ? response.substring(4) : response;
                        showAuthBanner(err, false);
                    }
                } catch (Exception ex) {
                    showAuthBanner("Connection lost: " + ex.getMessage(), false);
                }
            }
        }.execute();
    }

    private void showAuthBanner(String message, boolean success) {
        authBanner.setFillColor(success ? SUCCESS_BG : ERROR_BG);
        authBannerLabel.setForeground(success ? SUCCESS_FG : ERROR_FG);
        authBannerLabel.setText("<html>" + escapeHtml(message) + "</html>");
        authBanner.setVisible(true);
        authBanner.revalidate();
        authBanner.repaint();
    }

    private JPanel buildChatView() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_APP);

        // Dark left sidebar (Group Chat + Online People list)
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(BG_HEADER);
        sidebar.setPreferredSize(new Dimension(260, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, new Color(30, 41, 59)));

        JPanel sbBrand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        sbBrand.setOpaque(false);
        sbBrand.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(30, 41, 59)),
                new EmptyBorder(14, 16, 14, 16)
        ));
        sbBrand.add(new BrandIcon(34));
        JPanel sbBrandText = new JPanel();
        sbBrandText.setOpaque(false);
        sbBrandText.setLayout(new BoxLayout(sbBrandText, BoxLayout.Y_AXIS));
        JLabel sbName = new JLabel("Java Chat");
        sbName.setFont(FONT_BODY_BOLD);
        sbName.setForeground(Color.WHITE);
        JPanel connRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        connRow.setOpaque(false);
        sidebarConnDot = new StatusDot(ONLINE_GREEN, 7);
        sidebarConnLabel = new JLabel("Connected");
        sidebarConnLabel.setFont(FONT_TINY);
        sidebarConnLabel.setForeground(TEXT_ON_DARK_MUTED);
        connRow.add(sidebarConnDot);
        connRow.add(sidebarConnLabel);
        sbBrandText.add(sbName);
        sbBrandText.add(connRow);
        sbBrand.add(sbBrandText);
        sidebar.add(sbBrand, BorderLayout.NORTH);

        sidebarList = new JPanel();
        sidebarList.setLayout(new BoxLayout(sidebarList, BoxLayout.Y_AXIS));
        sidebarList.setBackground(BG_HEADER);
        sidebarList.setBorder(new EmptyBorder(12, 10, 12, 10));
        JPanel sbListHolder = new JPanel(new BorderLayout());
        sbListHolder.setBackground(BG_HEADER);
        sbListHolder.add(sidebarList, BorderLayout.NORTH);

        JScrollPane sbScroll = new JScrollPane(sbListHolder);
        sbScroll.setBorder(BorderFactory.createEmptyBorder());
        sbScroll.getViewport().setBackground(BG_HEADER);
        sbScroll.getVerticalScrollBar().setPreferredSize(new Dimension(0, 0));
        sbScroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 0));
        sidebar.add(sbScroll, BorderLayout.CENTER);

        sidebarMeArea = new JPanel(new BorderLayout(8, 0));
        sidebarMeArea.setBackground(BG_HEADER);
        sidebarMeArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(30, 41, 59)),
                new EmptyBorder(12, 14, 12, 14)
        ));
        sidebar.add(sidebarMeArea, BorderLayout.SOUTH);
        root.add(sidebar, BorderLayout.WEST);

        // Right main chat pane
        JPanel mainPane = new JPanel(new BorderLayout());
        mainPane.setBackground(BG_APP);

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(BG_SURFACE);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                new EmptyBorder(12, 20, 12, 20)
        ));

        JPanel headerLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        headerLeft.setOpaque(false);
        headerAvatarHolder = new JPanel(new BorderLayout());
        headerAvatarHolder.setOpaque(false);

        JPanel headerText = new JPanel();
        headerText.setOpaque(false);
        headerText.setLayout(new BoxLayout(headerText, BoxLayout.Y_AXIS));
        headerTitleLabel = new JLabel("Group Chat");
        headerTitleLabel.setFont(FONT_HEADING);
        headerTitleLabel.setForeground(TEXT_DARK);
        JPanel statusRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        statusRow.setOpaque(false);
        headerStatusDot = new StatusDot(ONLINE_GREEN, 8);
        headerStatusLabel = new JLabel("Everyone online");
        headerStatusLabel.setFont(FONT_TINY);
        headerStatusLabel.setForeground(TEXT_MUTED);
        statusRow.add(headerStatusDot);
        statusRow.add(headerStatusLabel);
        headerText.add(headerTitleLabel);
        headerText.add(statusRow);

        headerLeft.add(headerAvatarHolder);
        headerLeft.add(headerText);
        header.add(headerLeft, BorderLayout.WEST);
        mainPane.add(header, BorderLayout.NORTH);

        // Message list
        messageList = new JPanel();
        messageList.setLayout(new BoxLayout(messageList, BoxLayout.Y_AXIS));
        messageList.setBackground(BG_APP);
        messageList.setBorder(new EmptyBorder(18, 22, 18, 22));
        JPanel listHolder = new JPanel(new BorderLayout());
        listHolder.setBackground(BG_APP);
        listHolder.add(messageList, BorderLayout.NORTH);
        messageScroll = new JScrollPane(listHolder);
        UITheme.styleScrollPane(messageScroll);
        mainPane.add(messageScroll, BorderLayout.CENTER);

        // Bottom composer
        JPanel composerOuter = new JPanel(new BorderLayout());
        composerOuter.setBackground(BG_SURFACE);
        composerOuter.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
                new EmptyBorder(12, 20, 14, 20)
        ));
        JPanel composerRow = new JPanel(new BorderLayout(10, 0));
        composerRow.setOpaque(false);
        messageField = new ModernTextField("", "Message Group Chat...");
        messageField.setPreferredSize(new Dimension(0, 44));
        messageField.addActionListener(e -> sendMessage());
        sendButton = new RoundedButton("Send", PRIMARY, PRIMARY_HOVER, Color.WHITE, 10);
        sendButton.setPreferredSize(new Dimension(104, 44));
        sendButton.setEnabled(false);
        sendButton.addActionListener(e -> sendMessage());
        composerRow.add(messageField, BorderLayout.CENTER);
        composerRow.add(sendButton, BorderLayout.EAST);
        composerOuter.add(composerRow, BorderLayout.CENTER);
        mainPane.add(composerOuter, BorderLayout.SOUTH);

        root.add(mainPane, BorderLayout.CENTER);
        return root;
    }

    private void enterChatRoom(String username) {
        this.currentUser = username;
        setTitle("Java Chat Application — " + username);

        sidebarMeArea.removeAll();
        JPanel meLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        meLeft.setOpaque(false);
        meLeft.add(new AvatarBadge(username, 30));
        JPanel meText = new JPanel();
        meText.setOpaque(false);
        meText.setLayout(new BoxLayout(meText, BoxLayout.Y_AXIS));
        JLabel meName = new JLabel(username);
        meName.setFont(FONT_SMALL_BOLD);
        meName.setForeground(Color.WHITE);
        JLabel meSub = new JLabel("Active now");
        meSub.setFont(FONT_TINY);
        meSub.setForeground(TEXT_ON_DARK_MUTED);
        meText.add(meName);
        meText.add(meSub);
        meLeft.add(meText);
        sidebarMeArea.add(meLeft, BorderLayout.CENTER);

        RoundedButton leaveBtn = new RoundedButton("Exit", new Color(30, 41, 59), new Color(51, 65, 85), Color.WHITE, 8);
        leaveBtn.setFont(FONT_TINY);
        leaveBtn.setBorder(new EmptyBorder(6, 12, 6, 12));
        leaveBtn.setBorderColor(new Color(51, 65, 85));
        leaveBtn.addActionListener(e -> { closeConnection(); dispose(); });
        sidebarMeArea.add(leaveBtn, BorderLayout.EAST);
        sidebarMeArea.revalidate();
        sidebarMeArea.repaint();

        sendButton.setEnabled(true);
        activeChat = GROUP_KEY;
        renderSidebar();
        renderHeader();
        renderMessages();
        cardLayout.show(rootCards, VIEW_CHAT);
        SwingUtilities.invokeLater(() -> messageField.requestFocusInWindow());

        Thread reader = new Thread(this::readMessages, "server-message-reader");
        reader.setDaemon(true);
        reader.start();
    }

    private void sendMessage() {
        String message = messageField.getText().trim();
        if (message.isEmpty() || currentUser == null || disconnected) return;
        if (GROUP_KEY.equals(activeChat)) {
            out.println("MSG|" + Protocol.encode(message));
        } else {
            out.println("DM|" + Protocol.encode(activeChat) + "|" + Protocol.encode(message));
        }
        messageField.setText("");
        messageField.requestFocusInWindow();
    }

    private void readMessages() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                final String received = line;
                SwingUtilities.invokeLater(() -> handleServerLine(received));
            }
            if (!closing) SwingUtilities.invokeLater(this::showDisconnected);
        } catch (IOException ignored) {
            if (!closing) SwingUtilities.invokeLater(this::showDisconnected);
        }
    }

    private void handleServerLine(String line) {
        try {
            if (line.startsWith("USERS|")) {
                onlineUsers.clear();
                String csv = line.substring(6).trim();
                if (!csv.isEmpty()) {
                    for (String u : csv.split(",")) {
                        String name = u.trim();
                        if (!name.isEmpty()) {
                            onlineUsers.add(name);
                            if (!name.equals(currentUser)) knownPeople.add(name);
                        }
                    }
                }
                renderSidebar();
                renderHeader();
            } else if (line.startsWith("CHAT|")) {
                String[] p = line.split("\\|", 3);
                addEntry(GROUP_KEY, new ChatEntry("chat", p[1], Protocol.decode(p[2]), LocalTime.now().format(TIME_FMT)));
            } else if (line.startsWith("DM|")) {
                String[] p = line.split("\\|", 4);
                String from = p[1];
                String to = p[2];
                String text = Protocol.decode(p[3]);
                String peer = from.equals(currentUser) ? to : from;
                knownPeople.add(peer);
                addEntry(peer, new ChatEntry("chat", from, text, LocalTime.now().format(TIME_FMT)));
                renderSidebar();
            } else if (line.startsWith("SYSTEM|")) {
                addEntry(GROUP_KEY, new ChatEntry("system", "", line.substring(7), ""));
            } else if (line.startsWith("ERR|")) {
                addEntry(activeChat, new ChatEntry("error", "", line.substring(4), ""));
            }
        } catch (Exception e) {
            addEntry(activeChat, new ChatEntry("error", "", "Could not display a message.", ""));
        }
    }

    private void addEntry(String key, ChatEntry entry) {
        conversations.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
        if (activeChat.equals(key)) {
            renderMessages();
        } else if ("chat".equals(entry.kind()) && !entry.from().equals(currentUser)) {
            unread.put(key, unread.getOrDefault(key, 0) + 1);
            renderSidebar();
        }
    }

    private void selectChat(String key) {
        activeChat = key;
        unread.remove(key);
        renderSidebar();
        renderHeader();
        renderMessages();
        messageField.requestFocusInWindow();
    }

    private void renderSidebar() {
        sidebarList.removeAll();
        sidebarList.add(sectionLabel("ROOMS"));
        sidebarList.add(Box.createVerticalStrut(4));
        sidebarList.add(sidebarItem(GROUP_KEY, "Group Chat", onlineUsers.size() + " online", true, true, unread.getOrDefault(GROUP_KEY, 0)));
        sidebarList.add(Box.createVerticalStrut(14));

        List<String> onlineOthers = new ArrayList<>();
        List<String> offlineOthers = new ArrayList<>();
        for (String u : onlineUsers) {
            if (!u.equals(currentUser)) onlineOthers.add(u);
        }
        for (String u : knownPeople) {
            if (!u.equals(currentUser) && !onlineUsers.contains(u)) offlineOthers.add(u);
        }

        String peopleTitle = onlineOthers.isEmpty() ? "PEOPLE" : "PEOPLE (" + onlineOthers.size() + " ONLINE)";
        sidebarList.add(sectionLabel(peopleTitle));
        sidebarList.add(Box.createVerticalStrut(4));

        if (onlineOthers.isEmpty() && offlineOthers.isEmpty()) {
            JLabel empty = new JLabel("<html><body style='width:200px;'>No other users online yet. Open another client or browser tab to chat privately.</body></html>");
            empty.setFont(FONT_TINY);
            empty.setForeground(TEXT_ON_DARK_MUTED);
            empty.setBorder(new EmptyBorder(8, 10, 8, 10));
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            sidebarList.add(empty);
        } else {
            for (String u : onlineOthers) {
                sidebarList.add(sidebarItem(u, u, "Online • Direct message", false, true, unread.getOrDefault(u, 0)));
                sidebarList.add(Box.createVerticalStrut(3));
            }
            for (String u : offlineOthers) {
                sidebarList.add(sidebarItem(u, u, "Offline", false, false, unread.getOrDefault(u, 0)));
                sidebarList.add(Box.createVerticalStrut(3));
            }
        }
        sidebarList.revalidate();
        sidebarList.repaint();
    }

    private JLabel sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 10));
        l.setForeground(TEXT_ON_DARK_MUTED);
        l.setBorder(new EmptyBorder(4, 10, 2, 10));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private JPanel sidebarItem(String key, String title, String sub, boolean isGroup, boolean isOnline, int badgeCount) {
        boolean active = activeChat.equals(key);
        RoundedPanel item = new RoundedPanel(10, active ? PRIMARY : BG_HEADER, null);
        item.setLayout(new BorderLayout(10, 0));
        item.setBorder(new EmptyBorder(8, 10, 8, 10));
        item.setAlignmentX(Component.LEFT_ALIGNMENT);
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        if (isGroup) {
            RoundedPanel groupBadge = new RoundedPanel(16, active ? new Color(99, 102, 241) : new Color(51, 65, 85), null);
            groupBadge.setPreferredSize(new Dimension(32, 32));
            groupBadge.setLayout(new GridBagLayout());
            JLabel hash = new JLabel("#");
            hash.setFont(FONT_BODY_BOLD);
            hash.setForeground(Color.WHITE);
            groupBadge.add(hash);
            item.add(groupBadge, BorderLayout.WEST);
        } else {
            JPanel avWrap = new JPanel(new BorderLayout());
            avWrap.setOpaque(false);
            avWrap.add(new AvatarBadge(title, 32), BorderLayout.CENTER);
            item.add(avWrap, BorderLayout.WEST);
        }

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title);
        t.setFont(FONT_SMALL_BOLD);
        t.setForeground(Color.WHITE);
        JPanel subRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        subRow.setOpaque(false);
        if (!isGroup) {
            subRow.add(new StatusDot(isOnline ? ONLINE_GREEN : new Color(239, 68, 68), 6));
        }
        JLabel s = new JLabel(sub);
        s.setFont(FONT_TINY);
        s.setForeground(active ? new Color(224, 231, 255) : TEXT_ON_DARK_MUTED);
        subRow.add(s);
        subRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(t);
        text.add(subRow);
        item.add(text, BorderLayout.CENTER);

        if (badgeCount > 0) {
            RoundedPanel badge = new RoundedPanel(10, new Color(239, 68, 68), null);
            badge.setLayout(new GridBagLayout());
            badge.setBorder(new EmptyBorder(2, 6, 2, 6));
            JLabel num = new JLabel(String.valueOf(badgeCount));
            num.setFont(new Font("Segoe UI", Font.BOLD, 10));
            num.setForeground(Color.WHITE);
            badge.add(num);
            JPanel eastWrap = new JPanel(new GridBagLayout());
            eastWrap.setOpaque(false);
            eastWrap.add(badge);
            item.add(eastWrap, BorderLayout.EAST);
        }

        MouseAdapter ma = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (!activeChat.equals(key)) item.setFillColor(new Color(30, 41, 59));
            }
            @Override public void mouseExited(MouseEvent e) {
                if (!activeChat.equals(key)) item.setFillColor(BG_HEADER);
            }
            @Override public void mouseClicked(MouseEvent e) {
                selectChat(key);
            }
        };
        item.addMouseListener(ma);
        return item;
    }

    private void renderHeader() {
        headerAvatarHolder.removeAll();
        if (GROUP_KEY.equals(activeChat)) {
            RoundedPanel groupBadge = new RoundedPanel(18, new Color(51, 65, 85), null);
            groupBadge.setPreferredSize(new Dimension(36, 36));
            groupBadge.setLayout(new GridBagLayout());
            JLabel hash = new JLabel("#");
            hash.setFont(FONT_HEADING);
            hash.setForeground(Color.WHITE);
            groupBadge.add(hash);
            headerAvatarHolder.add(groupBadge, BorderLayout.CENTER);
            headerTitleLabel.setText("Group Chat");
            headerStatusDot.setColor(disconnected ? new Color(239, 68, 68) : ONLINE_GREEN);
            headerStatusLabel.setText(disconnected ? "Disconnected" : onlineUsers.size() + " online • " + serverLabel);
        } else {
            boolean isOnline = onlineUsers.contains(activeChat);
            headerAvatarHolder.add(new AvatarBadge(activeChat, 36), BorderLayout.CENTER);
            headerTitleLabel.setText(activeChat);
            headerStatusDot.setColor(isOnline && !disconnected ? ONLINE_GREEN : new Color(239, 68, 68));
            headerStatusLabel.setText("Private chat • " + (isOnline && !disconnected ? "Online" : "Offline"));
        }
        headerAvatarHolder.revalidate();
        headerAvatarHolder.repaint();
    }

    private void renderMessages() {
        messageList.removeAll();
        List<ChatEntry> entries = conversations.getOrDefault(activeChat, Collections.emptyList());
        if (entries.isEmpty()) {
            JPanel empty = new JPanel();
            empty.setOpaque(false);
            empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setBorder(new EmptyBorder(120, 40, 40, 40));
            JLabel t = new JLabel(GROUP_KEY.equals(activeChat)
                    ? "Welcome to Group Chat"
                    : "Private chat with " + activeChat);
            t.setFont(FONT_HEADING);
            t.setForeground(TEXT_DARK);
            t.setAlignmentX(Component.CENTER_ALIGNMENT);
            JLabel s = new JLabel(GROUP_KEY.equals(activeChat)
                    ? "Messages here are visible to everyone online."
                    : "Messages here are only visible to you and " + activeChat + ".");
            s.setFont(FONT_SMALL);
            s.setForeground(TEXT_MUTED);
            s.setAlignmentX(Component.CENTER_ALIGNMENT);
            empty.add(t);
            empty.add(Box.createVerticalStrut(6));
            empty.add(s);
            messageList.add(empty);
        } else {
            for (ChatEntry e : entries) {
                switch (e.kind()) {
                    case "chat" -> appendChatBubble(e.from(), e.text(), e.time(), e.from().equals(currentUser));
                    case "system" -> appendPill(e.text(), BG_SYSTEM_PILL, TEXT_SYSTEM);
                    case "error" -> appendPill(e.text(), ERROR_BG, ERROR_FG);
                }
            }
        }
        messageList.revalidate();
        messageList.repaint();
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = messageScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    private void appendChatBubble(String sender, String text, String time, boolean isSelf) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(0, 0, 10, 0));

        JPanel side = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        side.setOpaque(false);

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));

        JPanel meta = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 6, 0));
        meta.setOpaque(false);
        JLabel metaLabel = new JLabel(isSelf ? ("You • " + time) : (sender + " • " + time));
        metaLabel.setFont(FONT_TINY);
        metaLabel.setForeground(TEXT_MUTED);
        meta.add(metaLabel);
        stack.add(meta);
        stack.add(Box.createVerticalStrut(3));

        RoundedPanel bubble = new RoundedPanel(14, isSelf ? PRIMARY : BG_SURFACE, isSelf ? null : BORDER);
        bubble.setLayout(new BorderLayout());
        bubble.setBorder(new EmptyBorder(9, 13, 9, 13));
        JLabel msgLabel = new JLabel("<html><body style='max-width:340px;'>"
                + escapeHtml(text).replace("\n", "<br/>") + "</body></html>");
        msgLabel.setFont(FONT_BODY);
        msgLabel.setForeground(isSelf ? Color.WHITE : TEXT_DARK);
        bubble.add(msgLabel, BorderLayout.CENTER);

        JPanel bubbleAlign = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        bubbleAlign.setOpaque(false);
        bubbleAlign.add(bubble);
        stack.add(bubbleAlign);

        if (!isSelf) {
            JPanel avatarWrap = new JPanel(new BorderLayout());
            avatarWrap.setOpaque(false);
            avatarWrap.setBorder(new EmptyBorder(18, 0, 0, 10));
            avatarWrap.add(new AvatarBadge(sender, 32), BorderLayout.NORTH);
            side.add(avatarWrap);
        }
        side.add(stack);
        row.add(side, isSelf ? BorderLayout.EAST : BorderLayout.WEST);
        messageList.add(row);
    }

    private void appendPill(String text, Color bg, Color fg) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(4, 0, 10, 0));
        RoundedPanel pill = new RoundedPanel(14, bg, null);
        pill.setLayout(new BorderLayout());
        pill.setBorder(new EmptyBorder(4, 12, 4, 12));
        JLabel l = new JLabel(text);
        l.setFont(FONT_TINY);
        l.setForeground(fg);
        pill.add(l, BorderLayout.CENTER);
        row.add(pill);
        messageList.add(row);
    }

    private void showDisconnected() {
        disconnected = true;
        sidebarConnDot.setColor(new Color(239, 68, 68));
        sidebarConnLabel.setText("Disconnected");
        sendButton.setEnabled(false);
        messageField.setEnabled(false);
        renderHeader();
        addEntry(activeChat, new ChatEntry("system", "", "Disconnected from server", ""));
    }

    private JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_SMALL_BOLD);
        l.setForeground(TEXT_DARK);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private void closeConnection() {
        closing = true;
        try { out.println("QUIT"); socket.close(); } catch (Exception ignored) {}
    }
}
