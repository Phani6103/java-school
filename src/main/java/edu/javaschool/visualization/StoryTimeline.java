package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.IntConsumer;

/** Clickable list of everything that happened, in order. Click a row to jump to that step. */
final class StoryTimeline extends JPanel {
    static final int ROW = 62;

    private Story story = Story.build(List.of(), List.of(), false, "", List.of());
    private int selectedStep = -1;
    private int hover = -1;
    private IntConsumer onSelect = number -> { };

    StoryTimeline() {
        setBackground(Color.WHITE);
        setFocusable(true);
        setToolTipText("");
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                requestFocusInWindow();
                int index = event.getY() / ROW;
                if (index >= 0 && index < story.items().size()) onSelect.accept(story.items().get(index).stepNumber());
            }

            @Override
            public void mouseExited(MouseEvent event) {
                hover = -1;
                repaint();
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int index = event.getY() / ROW;
                if (index != hover) {
                    hover = index;
                    repaint();
                }
            }
        });
        bindKey(KeyEvent.VK_DOWN, 1);
        bindKey(KeyEvent.VK_UP, -1);
    }

    private void bindKey(int key, int direction) {
        String name = "move" + direction;
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                moveSelection(direction);
            }
        });
    }

    void setOnSelect(IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    void moveSelection(int direction) {
        int index = story.indexOfStep(selectedStep);
        for (int i = index + direction; i >= 0 && i < story.items().size(); i += direction) {
            if (story.items().get(i).isStep()) {
                onSelect.accept(story.items().get(i).stepNumber());
                return;
            }
        }
    }

    void show(Story story, int selectedStep) {
        this.story = story;
        this.selectedStep = selectedStep;
        setPreferredSize(new Dimension(300, Math.max(ROW, story.items().size() * ROW + 8)));
        revalidate();
        repaint();
        int index = story.indexOfStep(selectedStep);
        if (index >= 0) {
            Rectangle row = new Rectangle(0, index * ROW, 10, ROW);
            SwingUtilities.invokeLater(() -> scrollRectToVisible(new Rectangle(row.x, row.y - ROW, row.width, ROW * 3)));
        }
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        int index = event.getY() / ROW;
        if (index < 0 || index >= story.items().size()) return null;
        Story.Item item = story.items().get(index);
        StringBuilder text = new StringBuilder("<html><b>");
        text.append(title(item)).append("</b>");
        if (!item.source().isEmpty()) text.append("<br><code>").append(escape(item.source())).append("</code>");
        for (RuntimeEvent effect : item.effects()) text.append("<br>").append(escape(Story.describe(effect)));
        return text.append("</html>").toString();
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String title(Story.Item item) {
        return switch (item.type()) {
            case THREAD_START -> item.stepNumber() == 1 ? "Program starts on thread " + item.threadName()
                    : "Thread " + item.threadName() + " starts";
            case THREAD_END -> "Thread " + item.threadName() + " finishes";
            case PROGRAM_END -> "Program finished";
            case STEP -> "Step " + item.stepNumber() + "  |  line " + item.line();
        };
    }

    /** The most informative observed effect, plus how many others were recorded. */
    static String effectSummary(List<RuntimeEvent> effects) {
        if (effects.isEmpty()) return "";
        RuntimeEvent best = effects.getFirst();
        for (RuntimeEvent event : effects) {
            if (priority(event.kind()) > priority(best.kind())) best = event;
        }
        String text = Story.describe(best);
        return effects.size() > 1 ? text + "  (+" + (effects.size() - 1) + " more)" : text;
    }

    private static int priority(RuntimeEvent.Kind kind) {
        return switch (kind) {
            case EXCEPTION -> 5;
            case PRINTED -> 4;
            case THREAD_STARTED, THREAD_ENDED -> 3;
            case CALL -> 2;
            case RETURN -> 1;
        };
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (story.items().isEmpty()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString("Waiting for the first step...", 14, 28);
                return;
            }
            Rectangle clip = g.getClipBounds();
            int first = Math.max(0, clip.y / ROW);
            int last = Math.min(story.items().size() - 1, (clip.y + clip.height) / ROW);
            int selectedIndex = story.indexOfStep(selectedStep);
            for (int i = first; i <= last; i++) paintRow(g, i, i == selectedIndex, i > selectedIndex && selectedIndex >= 0);
        } finally {
            g.dispose();
        }
    }

    private void paintRow(Graphics2D g, int index, boolean selected, boolean future) {
        Story.Item item = story.items().get(index);
        int y = index * ROW;
        int width = getWidth();
        Color thread = Palette.thread(story.threadIndex(item.threadId()));
        Composite original = g.getComposite();
        if (future) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.setColor(selected ? Palette.SELECTED_FILL : index == hover ? new Color(242, 246, 250) : Color.WHITE);
        g.fillRect(0, y, width, ROW);
        g.setColor(thread);
        g.fillRect(0, y, 5, ROW);
        g.setColor(new Color(225, 229, 234));
        g.drawLine(5, y + ROW - 1, width, y + ROW - 1);
        if (selected) {
            g.setColor(Palette.SELECTED);
            g.setStroke(new BasicStroke(2f));
            g.drawRect(1, y + 1, width - 3, ROW - 3);
            g.setStroke(new BasicStroke(1f));
        }
        int left = 14;
        int textWidth = width - left - 8;
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        g.setColor(item.isStep() ? Color.BLACK : thread);
        draw(g, (item.isStep() ? "" : markerGlyph(item) + " ") + title(item), left, y + 17,
                item.isStep() ? textWidth - 90 : textWidth);
        if (item.isStep()) {
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(thread);
            String name = item.threadName();
            int w = g.getFontMetrics().stringWidth(name);
            g.drawString(name, Math.max(left, width - w - 8), y + 17);
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            g.setColor(new Color(40, 40, 40));
            draw(g, item.source().isEmpty() ? "(source not displayed)" : item.source(), left, y + 34, textWidth);
            g.setFont(new Font(Font.SANS_SERIF, item.effectsKnown() ? Font.PLAIN : Font.ITALIC, 11));
            if (!item.effectsKnown()) {
                g.setColor(Palette.CONCEPT);
                draw(g, "not run yet", left, y + 52, textWidth);
            } else if (item.effects().isEmpty()) {
                g.setColor(Palette.CONCEPT);
                draw(g, "ran - nothing else recorded", left, y + 52, textWidth);
            } else {
                RuntimeEvent focus = item.effects().getFirst();
                for (RuntimeEvent event : item.effects()) {
                    if (priority(event.kind()) > priority(focus.kind())) focus = event;
                }
                g.setColor(Palette.event(focus.kind()));
                draw(g, "> " + effectSummary(item.effects()), left, y + 52, textWidth);
            }
        } else {
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(Palette.CONCEPT);
            draw(g, markerCaption(item), left, y + 38, textWidth);
        }
        g.setComposite(original);
    }

    private static String markerGlyph(Story.Item item) {
        return item.type() == Story.Type.THREAD_START ? ">" : "#";
    }

    private static String markerCaption(Story.Item item) {
        return switch (item.type()) {
            case THREAD_START -> item.stepNumber() == 1 ? "Java starts the JVM and calls main()"
                    : "a new thread begins to run";
            case THREAD_END -> "its work is done";
            case PROGRAM_END -> "no threads left to run";
            case STEP -> "";
        };
    }

    private static void draw(Graphics2D g, String text, int x, int y, int width) {
        FontMetrics metrics = g.getFontMetrics();
        int end = text.length();
        while (end > 1 && metrics.stringWidth(end == text.length() ? text : text.substring(0, end) + "...") > width) end--;
        g.drawString(end == text.length() ? text : text.substring(0, end) + "...", x, y);
    }
}
