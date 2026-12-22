package com.gokul.chat.client;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static com.gokul.chat.client.UITheme.*;

public class ChatClient {
    public static void main(String[] args) {
        UITheme.setup();
        SwingUtilities.invokeLater(ChatClient::showConnectDialog);
    }

    private static void showConnectDialog() {
        JFrame frame = new JFrame("Java Chat Application — Connect");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setSize(440, 420);
        frame.setResizable(false);
        frame.setLocationRelativeTo(null);

        JPanel root = new JPanel(new GridBagLayout());
        root.setBackground(BG_APP);
        root.setBorder(new EmptyBorder(24, 24, 24, 24));

        RoundedPanel card = new RoundedPanel(18, BG_SURFACE, BORDER);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(28, 28, 28, 28));
        card.setPreferredSize(new Dimension(370, 340));

        // Brand header
        JPanel brandRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        brandRow.setOpaque(false);
        brandRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        brandRow.add(new BrandIcon(42));
        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Java Chat");
        title.setFont(FONT_TITLE);
        title.setForeground(TEXT_DARK);
        JLabel subtitle = new JLabel("Connect to a chat server");
        subtitle.setFont(FONT_SMALL);
        subtitle.setForeground(TEXT_MUTED);
        brandText.add(title);
        brandText.add(subtitle);
        brandRow.add(brandText);
        card.add(brandRow);
        card.add(Box.createVerticalStrut(24));

        // Error banner (hidden initially)
        RoundedPanel errorBanner = new RoundedPanel(8, ERROR_BG, null);
        errorBanner.setLayout(new BorderLayout());
        errorBanner.setBorder(new EmptyBorder(8, 10, 8, 10));
        errorBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        errorBanner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        JLabel errorLabel = new JLabel();
        errorLabel.setFont(FONT_SMALL);
        errorLabel.setForeground(ERROR_FG);
        errorBanner.add(errorLabel, BorderLayout.CENTER);
        errorBanner.setVisible(false);

        // Host field
        JLabel hostLabel = fieldLabel("Server Address");
        ModernTextField hostField = new ModernTextField("localhost", "e.g. localhost or 192.168.1.10");
        hostField.setAlignmentX(Component.LEFT_ALIGNMENT);
        hostField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        // Port field
        JLabel portLabel = fieldLabel("Port");
        ModernTextField portField = new ModernTextField("5000", "5000");
        portField.setAlignmentX(Component.LEFT_ALIGNMENT);
        portField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        // Connect button
        RoundedButton connectBtn = new RoundedButton("Connect", PRIMARY, PRIMARY_HOVER, Color.WHITE, 10);
        connectBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        connectBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));

        card.add(hostLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(hostField);
        card.add(Box.createVerticalStrut(14));
        card.add(portLabel);
        card.add(Box.createVerticalStrut(6));
        card.add(portField);
        card.add(Box.createVerticalStrut(12));
        card.add(errorBanner);
        card.add(Box.createVerticalGlue());
        card.add(Box.createVerticalStrut(12));
        card.add(connectBtn);

        Runnable doConnect = () -> {
            String host = hostField.getText().trim();
            String portText = portField.getText().trim();
            if (host.isEmpty()) {
                showError(errorBanner, errorLabel, "Please enter a server address.");
                return;
            }
            int port;
            try {
                port = Integer.parseInt(portText);
                if (port < 1 || port > 65535) throw new NumberFormatException();
            } catch (NumberFormatException ex) {
                showError(errorBanner, errorLabel, "Port must be a number between 1 and 65535.");
                return;
            }

            errorBanner.setVisible(false);
            connectBtn.setEnabled(false);
            connectBtn.setText("Connecting...");

            new SwingWorker<Socket, Void>() {
                @Override
                protected Socket doInBackground() throws Exception {
                    return new Socket(host, port);
                }

                @Override
                protected void done() {
                    try {
                        Socket socket = get();
                        BufferedReader in = new BufferedReader(new InputStreamReader(
                                socket.getInputStream(), StandardCharsets.UTF_8));
                        PrintWriter out = new PrintWriter(new OutputStreamWriter(
                                socket.getOutputStream(), StandardCharsets.UTF_8), true);
                        frame.dispose();
                        new ChatWindow(socket, in, out, host + ":" + port);
                    } catch (Exception ex) {
                        connectBtn.setEnabled(true);
                        connectBtn.setText("Connect");
                        showError(errorBanner, errorLabel,
                                "Could not connect to " + host + ":" + port + ". Is the server running?");
                    }
                }
            }.execute();
        };

        connectBtn.addActionListener(e -> doConnect.run());
        hostField.addActionListener(e -> portField.requestFocusInWindow());
        portField.addActionListener(e -> doConnect.run());

        root.add(card);
        frame.setContentPane(root);
        frame.setVisible(true);
        SwingUtilities.invokeLater(connectBtn::requestFocusInWindow);
    }

    private static JLabel fieldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_SMALL_BOLD);
        l.setForeground(TEXT_DARK);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static void showError(RoundedPanel banner, JLabel label, String message) {
        label.setText("<html>" + message + "</html>");
        banner.setVisible(true);
        banner.revalidate();
        banner.repaint();
    }
}
