package com.gokul.chat.client;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/** Shared modern color palette, fonts, and lightweight custom Java2D Swing components. */
public final class UITheme {
    // Palette
    public static final Color BG_APP = new Color(241, 245, 249);        // #F1F5F9
    public static final Color BG_SURFACE = Color.WHITE;                  // #FFFFFF
    public static final Color BG_HEADER = new Color(15, 23, 42);        // #0F172A
    public static final Color BG_SYSTEM_PILL = new Color(226, 232, 240);// #E2E8F0
    public static final Color BG_TOGGLE = new Color(241, 245, 249);     // #F1F5F9

    public static final Color PRIMARY = new Color(79, 70, 229);         // #4F46E5
    public static final Color PRIMARY_HOVER = new Color(67, 56, 202);   // #4338CA
    public static final Color PRIMARY_SOFT = new Color(238, 242, 255);  // #EEF2FF
    public static final Color PRIMARY_DISABLED = new Color(199, 210, 254);

    public static final Color TEXT_DARK = new Color(15, 23, 42);        // #0F172A
    public static final Color TEXT_MUTED = new Color(100, 116, 139);    // #64748B
    public static final Color TEXT_SYSTEM = new Color(71, 85, 105);     // #475569
    public static final Color TEXT_ON_DARK_MUTED = new Color(148, 163, 184);

    public static final Color BORDER = new Color(226, 232, 240);        // #E2E8F0
    public static final Color BORDER_FOCUS = PRIMARY;

    public static final Color SUCCESS_BG = new Color(220, 252, 231);    // #DCFCE7
    public static final Color SUCCESS_FG = new Color(22, 101, 52);      // #166534
    public static final Color ERROR_BG = new Color(254, 226, 226);      // #FEE2E2
    public static final Color ERROR_FG = new Color(153, 27, 27);        // #991B1B
    public static final Color ONLINE_GREEN = new Color(34, 197, 94);    // #22C55E

    private static final Color[] AVATAR_COLORS = {
            new Color(79, 70, 229),  // Indigo
            new Color(14, 165, 233), // Sky
            new Color(16, 185, 129), // Emerald
            new Color(245, 158, 11), // Amber
            new Color(236, 72, 153), // Pink
            new Color(139, 92, 246), // Violet
            new Color(20, 184, 166), // Teal
            new Color(239, 68, 68)   // Rose
    };

    // Fonts
    public static final Font FONT_TITLE = font(Font.BOLD, 20);
    public static final Font FONT_HEADING = font(Font.BOLD, 16);
    public static final Font FONT_BODY = font(Font.PLAIN, 14);
    public static final Font FONT_BODY_BOLD = font(Font.BOLD, 14);
    public static final Font FONT_SMALL = font(Font.PLAIN, 12);
    public static final Font FONT_SMALL_BOLD = font(Font.BOLD, 12);
    public static final Font FONT_TINY = font(Font.PLAIN, 11);

    private UITheme() {}

    public static void setup() {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {}
        UIManager.put("Panel.background", BG_APP);
        UIManager.put("OptionPane.background", BG_SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT_DARK);
        UIManager.put("OptionPane.messageFont", FONT_BODY);
    }

    private static Font font(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    public static Color avatarColor(String name) {
        if (name == null || name.isBlank()) return PRIMARY;
        int idx = Math.abs(name.toLowerCase().hashCode()) % AVATAR_COLORS.length;
        return AVATAR_COLORS[idx];
    }

    public static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String trimmed = name.trim();
        String[] parts = trimmed.split("[_\\s-]+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase();
        }
        return trimmed.substring(0, Math.min(2, trimmed.length())).toUpperCase();
    }

    public static void styleScrollPane(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(BG_APP);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        scroll.getVerticalScrollBar().setUI(new ModernScrollBarUI());
        scroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 0));
    }

    /** Rounded container with optional hairline border. */
    public static class RoundedPanel extends JPanel {
        private final int radius;
        private Color fillColor;
        private Color strokeColor;

        public RoundedPanel(int radius, Color fillColor, Color strokeColor) {
            this.radius = radius;
            this.fillColor = fillColor;
            this.strokeColor = strokeColor;
            setOpaque(false);
        }

        public void setFillColor(Color fillColor) { this.fillColor = fillColor; repaint(); }
        public void setStrokeColor(Color strokeColor) { this.strokeColor = strokeColor; repaint(); }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            Shape shape = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, radius, radius);
            if (fillColor != null) {
                g2.setColor(fillColor);
                g2.fill(shape);
            }
            if (strokeColor != null) {
                g2.setColor(strokeColor);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(shape);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Modern rounded button with hover/disabled states. */
    public static class RoundedButton extends JButton {
        private final int radius;
        private Color baseColor;
        private Color hoverColor;
        private Color disabledColor;
        private Color borderColor;
        private boolean hovered = false;

        public RoundedButton(String text, Color baseColor, Color hoverColor, Color foreground, int radius) {
            super(text);
            this.baseColor = baseColor;
            this.hoverColor = hoverColor;
            this.disabledColor = PRIMARY_DISABLED;
            this.radius = radius;
            setForeground(foreground);
            setFont(FONT_BODY_BOLD);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(10, 18, 10, 18));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
            });
        }

        public void setColors(Color base, Color hover, Color fg) {
            this.baseColor = base;
            this.hoverColor = hover;
            setForeground(fg);
            repaint();
        }

        public void setBorderColor(Color borderColor) { this.borderColor = borderColor; repaint(); }
        public void setDisabledColor(Color disabledColor) { this.disabledColor = disabledColor; }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = !isEnabled() ? disabledColor : (hovered ? hoverColor : baseColor);
            Shape shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, radius, radius);
            if (fill != null) {
                g2.setColor(fill);
                g2.fill(shape);
            }
            if (borderColor != null) {
                g2.setColor(borderColor);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(shape);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Clean rounded text input with focus ring and placeholder text. */
    public static class ModernTextField extends JTextField {
        private final String placeholder;
        private boolean focused = false;

        public ModernTextField(String text, String placeholder) {
            super(text);
            this.placeholder = placeholder;
            setFont(FONT_BODY);
            setForeground(TEXT_DARK);
            setCaretColor(PRIMARY);
            setOpaque(false);
            setBorder(new EmptyBorder(10, 12, 10, 12));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Shape shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 10, 10);
            g2.setColor(BG_SURFACE);
            g2.fill(shape);
            g2.setColor(focused ? BORDER_FOCUS : BORDER);
            g2.setStroke(new BasicStroke(focused ? 1.6f : 1f));
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
            if (getText().isEmpty() && placeholder != null && !placeholder.isEmpty()) {
                Graphics2D g3 = (Graphics2D) g.create();
                g3.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g3.setColor(TEXT_MUTED);
                g3.setFont(getFont());
                Insets in = getInsets();
                FontMetrics fm = g3.getFontMetrics();
                g3.drawString(placeholder, in.left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                g3.dispose();
            }
        }
    }

    /** Clean rounded password input with focus ring and placeholder text. */
    public static class ModernPasswordField extends JPasswordField {
        private final String placeholder;
        private boolean focused = false;

        public ModernPasswordField(String placeholder) {
            this.placeholder = placeholder;
            setFont(FONT_BODY);
            setForeground(TEXT_DARK);
            setCaretColor(PRIMARY);
            setOpaque(false);
            setBorder(new EmptyBorder(10, 12, 10, 12));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Shape shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 10, 10);
            g2.setColor(BG_SURFACE);
            g2.fill(shape);
            g2.setColor(focused ? BORDER_FOCUS : BORDER);
            g2.setStroke(new BasicStroke(focused ? 1.6f : 1f));
            g2.draw(shape);
            g2.dispose();
            super.paintComponent(g);
            if (getPassword().length == 0 && placeholder != null && !placeholder.isEmpty()) {
                Graphics2D g3 = (Graphics2D) g.create();
                g3.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g3.setColor(TEXT_MUTED);
                g3.setFont(getFont());
                Insets in = getInsets();
                FontMetrics fm = g3.getFontMetrics();
                g3.drawString(placeholder, in.left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                g3.dispose();
            }
        }
    }

    /** Circular user initials avatar badge. */
    public static class AvatarBadge extends JComponent {
        private final String label;
        private final Color bg;
        private final int size;

        public AvatarBadge(String name, int size) {
            this.label = initials(name);
            this.bg = avatarColor(name);
            this.size = size;
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(bg);
            g2.fillOval(0, 0, size, size);
            g2.setColor(Color.WHITE);
            g2.setFont(new Font("Segoe UI", Font.BOLD, Math.max(10, size / 3 + 1)));
            FontMetrics fm = g2.getFontMetrics();
            int x = (size - fm.stringWidth(label)) / 2;
            int y = (size + fm.getAscent() - fm.getDescent()) / 2;
            g2.drawString(label, x, y);
            g2.dispose();
        }
    }

    /** Crisp vector chat bubble brand icon. */
    public static class BrandIcon extends JComponent {
        private final int size;

        public BrandIcon(int size) {
            this.size = size;
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(PRIMARY);
            g2.fillRoundRect(0, 0, size, size, size / 3, size / 3);

            int pad = Math.max(5, size / 5);
            int bw = size - pad * 2;
            int bh = (int) (bw * 0.72);
            int by = (size - bh) / 2 - size / 18;
            g2.setColor(Color.WHITE);
            g2.fillRoundRect(pad, by, bw, bh, bh / 2, bh / 2);

            int[] tx = {pad + bw / 5, pad + bw / 5, pad + bw / 2};
            int[] ty = {by + bh - 2, by + bh + size / 8, by + bh - 2};
            g2.fillPolygon(tx, ty, 3);

            g2.setColor(PRIMARY);
            int dot = Math.max(2, size / 11);
            int dy = by + (bh - dot) / 2;
            int gap = dot + Math.max(2, size / 16);
            int sx = (size - (dot * 3 + (gap - dot) * 2)) / 2;
            g2.fillOval(sx, dy, dot, dot);
            g2.fillOval(sx + gap, dy, dot, dot);
            g2.fillOval(sx + gap * 2, dy, dot, dot);
            g2.dispose();
        }
    }

    /** Small green online status indicator dot. */
    public static class StatusDot extends JComponent {
        private Color color;
        private final int size;

        public StatusDot(Color color, int size) {
            this.color = color;
            this.size = size;
            Dimension d = new Dimension(size, size);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        public void setColor(Color color) { this.color = color; repaint(); }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillOval(0, 0, size, size);
            g2.dispose();
        }
    }

    /** Slim modern scrollbar styling. */
    private static class ModernScrollBarUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() {
            thumbColor = new Color(203, 213, 225);
            trackColor = BG_APP;
        }
        @Override protected JButton createDecreaseButton(int orientation) { return zeroButton(); }
        @Override protected JButton createIncreaseButton(int orientation) { return zeroButton(); }
        private JButton zeroButton() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(isThumbRollover() ? TEXT_MUTED : thumbColor);
            g2.fillRoundRect(r.x + 1, r.y + 2, r.width - 2, r.height - 4, 6, 6);
            g2.dispose();
        }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            g.setColor(BG_APP);
            g.fillRect(r.x, r.y, r.width, r.height);
        }
    }
}
