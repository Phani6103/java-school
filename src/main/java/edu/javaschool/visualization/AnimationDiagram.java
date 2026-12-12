package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/** A general stack and object graph for a single recorded step. */
final class AnimationDiagram extends JPanel {
    private static final int ROOT_X = 20;
    private static final int ROOT_WIDTH = 190;
    private static final int OBJECT_X = 270;
    private static final int OBJECT_WIDTH = 290;
    private static final int TOP = 60;
    private static final int ROOT_HEIGHT = 46;
    private static final int FIELD_HEIGHT = 24;
    private static final int HEADER_HEIGHT = 38;
    private static final int GAP = 18;

    record Graph(List<ValueSnapshot> roots, Map<Long, ValueSnapshot> objects) {
        static Graph from(List<ValueSnapshot> values) {
            Map<Long, ValueSnapshot> objects = new LinkedHashMap<>();
            Queue<ValueSnapshot> pending = new ArrayDeque<>(values);
            while (!pending.isEmpty()) {
                ValueSnapshot value = pending.remove();
                if (isReference(value)) {
                    objects.merge(value.objectId(), value,
                            (first, next) -> score(next) > score(first) ? next : first);
                }
                pending.addAll(value.children());
            }
            return new Graph(List.copyOf(values), java.util.Collections.unmodifiableMap(objects));
        }

        private static int score(ValueSnapshot value) {
            int fields = (int) value.children().stream().filter(child -> !child.name().equals("...")).count();
            return fields * 2 + (value.value().contains("(cycle)") || value.value().contains("(depth limit)") ? 0 : 1);
        }
    }

    private Graph graph = Graph.from(List.of());
    private Map<Long, Rectangle> objects = Map.of();
    private String threadName = "";

    AnimationDiagram() {
        setBackground(Color.WHITE);
        showSnapshot(List.of(), "");
    }

    void showSnapshot(List<ValueSnapshot> values, String threadName) {
        this.threadName = threadName;
        graph = Graph.from(values);
        Map<Long, Rectangle> positions = new LinkedHashMap<>();
        int y = TOP;
        for (ValueSnapshot value : graph.objects().values()) {
            int height = HEADER_HEIGHT + Math.max(1, value.children().size()) * FIELD_HEIGHT;
            positions.put(value.objectId(), new Rectangle(OBJECT_X, y, OBJECT_WIDTH, height));
            y += height + GAP;
        }
        objects = positions;
        int rootsBottom = TOP + graph.roots().size() * (ROOT_HEIGHT + 8);
        setPreferredSize(new Dimension(630, Math.max(230, Math.max(y, rootsBottom) + 35)));
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            g.setColor(new Color(42, 84, 138));
            g.drawString("VARIABLES", ROOT_X, 22);
            drawClipped(g, threadName.isEmpty() ? "Waiting for a step" : "Thread: " + threadName,
                    ROOT_X, 42, ROOT_WIDTH);
            g.drawString("OBJECTS AND ARRAYS", OBJECT_X, 42);
            if (graph.roots().isEmpty()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString("No local variables captured for this thread.", ROOT_X, TOP + 20);
                g.drawString("The active thread may change as the program runs.", ROOT_X, TOP + 40);
                return;
            }
            drawReferences(g);
            int y = TOP;
            for (ValueSnapshot root : graph.roots()) {
                drawRoot(g, root, y);
                y += ROOT_HEIGHT + 8;
            }
            graph.objects().values().forEach(value -> drawObject(g, value, objects.get(value.objectId())));
        } finally {
            g.dispose();
        }
    }

    private void drawReferences(Graphics2D g) {
        g.setColor(new Color(91, 112, 137));
        int y = TOP;
        for (ValueSnapshot root : graph.roots()) {
            Rectangle target = objects.get(root.objectId());
            if (isReference(root) && target != null) {
                int startY = y + ROOT_HEIGHT / 2;
                int targetY = target.y + HEADER_HEIGHT / 2;
                int routeX = (ROOT_X + ROOT_WIDTH + OBJECT_X) / 2;
                g.drawLine(ROOT_X + ROOT_WIDTH, startY, routeX, startY);
                g.drawLine(routeX, startY, routeX, targetY);
                arrow(g, routeX, targetY, target.x, targetY);
            }
            y += ROOT_HEIGHT + 8;
        }
        for (ValueSnapshot value : graph.objects().values()) {
            Rectangle from = objects.get(value.objectId());
            int row = 0;
            for (ValueSnapshot child : value.children()) {
                Rectangle target = objects.get(child.objectId());
                if (isReference(child) && target != null) {
                    int startY = from.y + HEADER_HEIGHT + row * FIELD_HEIGHT + FIELD_HEIGHT / 2;
                    int targetY = target.y + HEADER_HEIGHT / 2;
                    int routeX = OBJECT_X + OBJECT_WIDTH + 45;
                    g.drawLine(OBJECT_X + OBJECT_WIDTH, startY, routeX, startY);
                    g.drawLine(routeX, startY, routeX, targetY);
                    arrow(g, routeX, targetY, target.x + target.width, targetY);
                }
                row++;
            }
        }
    }

    private void drawRoot(Graphics2D g, ValueSnapshot value, int y) {
        g.setColor(new Color(235, 244, 255));
        g.fillRoundRect(ROOT_X, y, ROOT_WIDTH, ROOT_HEIGHT, 10, 10);
        g.setColor(new Color(62, 107, 157));
        g.drawRoundRect(ROOT_X, y, ROOT_WIDTH, ROOT_HEIGHT, 10, 10);
        drawClipped(g, rootName(value.name()), ROOT_X + 9, y + 17, ROOT_WIDTH - 18);
        g.setColor(Color.BLACK);
        drawClipped(g, display(value), ROOT_X + 9, y + 35, ROOT_WIDTH - 18);
    }

    private void drawObject(Graphics2D g, ValueSnapshot value, Rectangle box) {
        g.setColor(new Color(247, 250, 254));
        g.fillRoundRect(box.x, box.y, box.width, box.height, 10, 10);
        g.setColor(new Color(62, 107, 157));
        g.drawRoundRect(box.x, box.y, box.width, box.height, 10, 10);
        g.drawLine(box.x, box.y + HEADER_HEIGHT, box.x + box.width, box.y + HEADER_HEIGHT);
        drawClipped(g, "#" + value.objectId() + "  " + objectName(value), box.x + 9, box.y + 24, box.width - 18);
        g.setColor(Color.BLACK);
        if (value.children().isEmpty()) {
            String empty = value.value().contains("[]@") && value.value().contains("(length 0)")
                    ? "(empty array)" : "(no captured fields)";
            g.drawString(empty, box.x + 9, box.y + HEADER_HEIGHT + 17);
        } else {
            int y = box.y + HEADER_HEIGHT + 17;
            for (ValueSnapshot child : value.children()) {
                drawClipped(g, child.name() + " = " + display(child), box.x + 9, y, box.width - 18);
                y += FIELD_HEIGHT;
            }
        }
    }

    private static boolean isReference(ValueSnapshot value) {
        return value.objectId() != 0 && !value.value().startsWith("\"")
                && value.value().contains("@" + value.objectId());
    }

    private static String display(ValueSnapshot value) {
        return isReference(value) ? "-> #" + value.objectId() : value.value();
    }

    private static String rootName(String name) {
        int separator = name.indexOf(": ");
        return separator < 0 ? name : name.substring(separator + 2) + " (" + name.substring(0, separator) + ")";
    }

    private static String objectName(ValueSnapshot value) {
        String text = value.value();
        int at = text.indexOf('@');
        int dot = text.lastIndexOf('.', at);
        return text.substring(dot + 1, at) + text.substring(at + 1 + Long.toString(value.objectId()).length());
    }

    private static void drawClipped(Graphics2D g, String text, int x, int y, int width) {
        FontMetrics metrics = g.getFontMetrics();
        if (metrics.stringWidth(text) <= width) {
            g.drawString(text, x, y);
            return;
        }
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + "...") > width) end--;
        g.drawString(text.substring(0, end) + "...", x, y);
    }

    private static void arrow(Graphics2D g, int x1, int y1, int x2, int y2) {
        g.drawLine(x1, y1, x2, y2);
        int direction = x2 > x1 ? -1 : 1;
        g.fillPolygon(new int[]{x2, x2 + direction * 7, x2 + direction * 7},
                new int[]{y2, y2 - 4, y2 + 4}, 3);
    }
}
