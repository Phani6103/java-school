package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Shows the selected thread's call stack; frames slide in when a method is called and out when it returns. */
final class CallStackStage extends JComponent {
    private static final int FRAME_HEIGHT = 36;
    private static final int GAP = 6;
    private static final int ANIMATION_MILLIS = 380;

    private List<RuntimeEvent.Frame> stack = List.of();
    private List<RuntimeEvent.Frame> leaving = List.of();
    private int entering;
    private String threadName = "";
    private String note = "";
    private double progress = 1;
    private long started;
    private final Timer timer = new Timer(20, event -> tick());

    CallStackStage() {
        setPreferredSize(new Dimension(250, 200));
        setBackground(Color.WHITE);
        setOpaque(true);
    }

    private void tick() {
        progress = Math.min(1, (System.nanoTime() - started) / (ANIMATION_MILLIS * 1_000_000.0));
        if (progress >= 1) timer.stop();
        repaint();
    }

    void stop() {
        timer.stop();
    }

    /** Frames of the selected thread, top (running) frame first. */
    void show(String threadName, List<RuntimeEvent.Frame> next, boolean animate) {
        List<RuntimeEvent.Frame> old = threadName.equals(this.threadName) ? stack : List.of();
        int common = 0;
        while (common < old.size() && common < next.size() && same(old.get(old.size() - 1 - common),
                next.get(next.size() - 1 - common))) {
            common++;
        }
        leaving = List.copyOf(old.subList(0, old.size() - common));
        entering = next.size() - common;
        note = !animate || old.isEmpty() ? ""
                : entering > 0 && leaving.isEmpty() ? "pushed: " + label(next.getFirst())
                : entering == 0 && !leaving.isEmpty() ? "popped: " + label(leaving.getFirst())
                : entering > 0 ? "popped " + leaving.size() + ", pushed " + entering : "";
        this.threadName = threadName;
        stack = List.copyOf(next);
        if (animate && (entering > 0 || !leaving.isEmpty())) {
            progress = 0;
            started = System.nanoTime();
            timer.start();
        } else {
            progress = 1;
            timer.stop();
        }
        repaint();
    }

    private static boolean same(RuntimeEvent.Frame a, RuntimeEvent.Frame b) {
        return a.className().equals(b.className()) && a.method().equals(b.method());
    }

    private static String label(RuntimeEvent.Frame frame) {
        return RuntimeEvent.label(frame.className(), frame.method());
    }

    String caption() {
        return note;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            g.setColor(Color.DARK_GRAY);
            g.drawString("Call stack - " + threadName, 8, 16);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(Palette.CONCEPT);
            g.drawString(note.isEmpty() ? "top = running now" : note, 8, 31);
            if (stack.isEmpty()) return;

            int capacity = Math.max(2, (getHeight() - 70) / (FRAME_HEIGHT + GAP));
            int shown = Math.min(stack.size(), capacity);
            int bottom = getHeight() - 12;
            int width = getWidth() - 20;
            if (stack.size() > shown) {
                g.setColor(Palette.CONCEPT);
                g.drawString("... " + (stack.size() - shown) + " older frames below", 10, bottom + 4);
                bottom -= 14;
            }
            double slide = 1 - progress;
            for (int i = 0; i < shown; i++) {
                int fromBottom = shown - 1 - i;
                RuntimeEvent.Frame frame = stack.get(i);
                int y = bottom - FRAME_HEIGHT - fromBottom * (FRAME_HEIGHT + GAP);
                boolean isNew = i < entering;
                float alpha = isNew ? (float) Math.max(0.05, progress) : 1f;
                if (isNew) y -= (int) (slide * 30);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                drawFrame(g, frame, 10, y, width, i == 0);
            }
            g.setComposite(AlphaComposite.SrcOver);
            if (!leaving.isEmpty() && progress < 1) {
                int y = bottom - FRAME_HEIGHT - shown * (FRAME_HEIGHT + GAP) + FRAME_HEIGHT;
                int shownLeaving = Math.min(2, leaving.size());
                for (int i = 0; i < shownLeaving; i++) {
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (1 - progress) * 0.8f));
                    drawFrame(g, leaving.get(i), 10, y - (int) (progress * 30) - i * (FRAME_HEIGHT + GAP),
                            width, false);
                }
                g.setComposite(AlphaComposite.SrcOver);
            }
        } finally {
            g.dispose();
        }
    }

    private void drawFrame(Graphics2D g, RuntimeEvent.Frame frame, int x, int y, int width, boolean top) {
        boolean user = frame.isUserCode();
        g.setColor(top ? Palette.SELECTED_FILL : user ? new Color(232, 241, 251) : new Color(242, 242, 242));
        g.fillRoundRect(x, y, width, FRAME_HEIGHT, 10, 10);
        g.setColor(top ? Palette.SELECTED : user ? Palette.thread(0) : new Color(150, 150, 150));
        g.setStroke(top ? new BasicStroke(2f) : new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                10f, user ? null : new float[]{4f, 3f}, 0f));
        g.drawRoundRect(x, y, width, FRAME_HEIGHT, 10, 10);
        g.setStroke(new BasicStroke(1f));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        g.setColor(user ? Color.BLACK : Palette.CONCEPT);
        clip(g, label(frame), x + 8, y + 15, width - 16);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        g.setColor(Palette.CONCEPT);
        String caption = user ? "your code, line " + frame.line() : "JDK code, " + frame.className();
        clip(g, top ? "running here - " + caption : caption, x + 8, y + 29, width - 16);
    }

    private static void clip(Graphics2D g, String text, int x, int y, int width) {
        FontMetrics metrics = g.getFontMetrics();
        int end = text.length();
        while (end > 1 && metrics.stringWidth(end == text.length() ? text : text.substring(0, end) + "...") > width) end--;
        g.drawString(end == text.length() ? text : text.substring(0, end) + "...", x, y);
    }

    List<RuntimeEvent.Frame> frames() {
        return new ArrayList<>(stack);
    }
}
