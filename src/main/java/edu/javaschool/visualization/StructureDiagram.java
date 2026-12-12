package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Line2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Draws bounded snapshots as boxes, references and indexed array cells. */
final class StructureDiagram extends JPanel {
    private static final int NODE_WIDTH = 120;
    private static final int NODE_HEIGHT = 64;
    private static final int X_GAP = 180;
    private static final int Y_GAP = 160;
    private static final int MARGIN = 40;
    private final DiagramModel.Kind kind;
    private DiagramModel model;
    private Layout layout;

    record Layout(Map<Long, Point> nodes, int arraysY, Dimension size) { }

    StructureDiagram(DiagramModel.Kind kind) {
        this.kind = kind;
        setBackground(Color.WHITE);
        showSnapshot(List.of());
    }

    void showSnapshot(List<ValueSnapshot> values) {
        model = DiagramModel.from(values, kind);
        layout = arrange(model, kind);
        setPreferredSize(layout.size());
        revalidate();
        repaint();
    }

    static Layout arrange(DiagramModel model, DiagramModel.Kind kind) {
        Map<Long, Point> positions = new LinkedHashMap<>();
        Map<Long, Integer> incoming = new HashMap<>();
        for (DiagramModel.Node node : model.nodes.values()) {
            for (DiagramModel.Link link : node.links()) {
                if (model.nodes.containsKey(link.target())) incoming.merge(link.target(), 1, Integer::sum);
            }
        }
        List<Long> starts = new ArrayList<>();
        for (long id : model.nodes.keySet()) if (!incoming.containsKey(id)) starts.add(id);
        starts.addAll(model.nodes.keySet());
        int[] cursor = {0, 0};
        for (long id : starts) {
            if (positions.containsKey(id)) continue;
            if (kind == DiagramModel.Kind.LIST) {
                long current = id;
                int column = 0;
                while (model.nodes.containsKey(current) && !positions.containsKey(current)) {
                    positions.put(current, new Point(MARGIN + column++ * X_GAP, 90 + cursor[1] * Y_GAP));
                    DiagramModel.Link next = link(model.nodes.get(current), "next");
                    current = next == null ? 0 : next.target();
                }
                cursor[1]++;
            } else if (kind == DiagramModel.Kind.TREE) {
                placeTree(id, 0, model, positions, new HashSet<>(), cursor);
                cursor[0]++;
            }
        }
        int maxX = positions.values().stream().mapToInt(p -> p.x + NODE_WIDTH).max().orElse(0);
        int maxY = positions.values().stream().mapToInt(p -> p.y + NODE_HEIGHT).max().orElse(0);
        int arraysY = maxY == 0 ? 50 : maxY + 100;
        int arrayWidth = model.arrays.stream().mapToInt(a -> MARGIN * 2 + Math.max(1, a.values().size()) * 90)
                .max().orElse(0);
        int width = Math.max(620, Math.max(maxX + 200, arrayWidth));
        int height = Math.max(260, arraysY + model.arrays.size() * 120 + 100);
        return new Layout(Map.copyOf(positions), arraysY, new Dimension(width, height));
    }

    private static void placeTree(long id, int depth, DiagramModel model, Map<Long, Point> positions,
                                  Set<Long> visiting, int[] cursor) {
        if (!model.nodes.containsKey(id) || positions.containsKey(id) || !visiting.add(id)) return;
        DiagramModel.Node node = model.nodes.get(id);
        DiagramModel.Link left = link(node, "left");
        if (left != null) placeTree(left.target(), depth + 1, model, positions, visiting, cursor);
        positions.put(id, new Point(MARGIN + cursor[0]++ * X_GAP, 90 + depth * Y_GAP));
        DiagramModel.Link right = link(node, "right");
        if (right != null) placeTree(right.target(), depth + 1, model, positions, visiting, cursor);
        visiting.remove(id);
    }

    private static DiagramModel.Link link(DiagramModel.Node node, String name) {
        return node.links().stream().filter(link -> link.name().equals(name)).findFirst().orElse(null);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            if (model.nodes.isEmpty() && model.arrays.isEmpty()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString(kind == DiagramModel.Kind.LIST
                        ? "No linked nodes or ArrayList in this step."
                        : kind == DiagramModel.Kind.TREE
                        ? "No nodes with left and right fields in this step."
                        : "No arrays in this step.", MARGIN, 55);
                return;
            }
            drawLinks(g);
            for (DiagramModel.Node node : model.nodes.values()) drawNode(g, node);
            drawArrays(g);
        } finally {
            g.dispose();
        }
    }

    private void drawNode(Graphics2D g, DiagramModel.Node node) {
        Point p = layout.nodes().get(node.id());
        if (p == null) return;
        List<String> names = model.roots.getOrDefault(node.id(), List.of());
        if (!names.isEmpty()) {
            g.setColor(new Color(42, 84, 138));
            String name = trim(String.join(", ", names), 22);
            g.drawString(name, p.x, p.y - 20);
            arrow(g, p.x + NODE_WIDTH / 2, p.y - 15, p.x + NODE_WIDTH / 2, p.y - 2);
        }
        g.setColor(new Color(224, 238, 252));
        g.fillRoundRect(p.x, p.y, NODE_WIDTH, NODE_HEIGHT, 10, 10);
        g.setColor(new Color(42, 84, 138));
        g.drawRoundRect(p.x, p.y, NODE_WIDTH, NODE_HEIGHT, 10, 10);
        g.drawLine(p.x, p.y + 24, p.x + NODE_WIDTH, p.y + 24);
        g.drawString(trim(node.type() + " #" + node.id(), 19), p.x + 7, p.y + 17);
        g.setColor(Color.BLACK);
        g.drawString(trim(node.value(), 19), p.x + 7, p.y + 48);
    }

    private void drawLinks(Graphics2D g) {
        g.setColor(new Color(80, 90, 105));
        g.setStroke(new BasicStroke(1.5f));
        for (DiagramModel.Node node : model.nodes.values()) {
            Point from = layout.nodes().get(node.id());
            if (from == null) continue;
            for (DiagramModel.Link link : node.links()) {
                Point to = layout.nodes().get(link.target());
                if (kind == DiagramModel.Kind.LIST) drawListLink(g, from, to, link);
                else drawTreeLink(g, from, to, link);
            }
        }
    }

    private void drawListLink(Graphics2D g, Point from, Point to, DiagramModel.Link link) {
        int x = from.x + NODE_WIDTH;
        int y = from.y + NODE_HEIGHT / 2;
        if (to == null) {
            arrow(g, x, y, x + 24, y);
            g.drawString(link.target() == 0 ? "null" : "not captured", x + 28, y + 4);
        } else if (to.y == from.y && to.x > from.x) {
            arrow(g, x, y, to.x, to.y + NODE_HEIGHT / 2);
        } else {
            int bottom = Math.max(from.y, to.y) + NODE_HEIGHT + 35;
            g.draw(new Line2D.Double(x, y, x + 15, y));
            g.draw(new Line2D.Double(x + 15, y, x + 15, bottom));
            g.draw(new Line2D.Double(x + 15, bottom, to.x + NODE_WIDTH / 2, bottom));
            arrow(g, to.x + NODE_WIDTH / 2, bottom, to.x + NODE_WIDTH / 2, to.y + NODE_HEIGHT);
        }
        g.drawString("next", x + 2, y - 6);
    }

    private void drawTreeLink(Graphics2D g, Point from, Point to, DiagramModel.Link link) {
        boolean left = link.name().equals("left");
        int x = from.x + (left ? 30 : NODE_WIDTH - 30);
        int y = from.y + NODE_HEIGHT;
        if (to == null) {
            g.drawString((left ? "L: " : "R: ") + (link.target() == 0 ? "null" : "not captured"),
                    from.x + (left ? 0 : 65), y + 18);
        } else {
            arrow(g, x, y, to.x + NODE_WIDTH / 2, to.y);
            g.drawString(left ? "L" : "R", x + (left ? -12 : 4), y + 15);
        }
    }

    private void drawArrays(Graphics2D g) {
        int y = layout.arraysY();
        for (DiagramModel.ArrayRow row : model.arrays) {
            g.setColor(new Color(42, 84, 138));
            g.drawString(trim(row.name(), 90), MARGIN, y);
            int x = MARGIN;
            if (row.values().isEmpty()) g.drawString(row.note().isEmpty() ? "(empty)" : "(not captured)", x, y + 35);
            for (int i = 0; i < row.values().size(); i++) {
                g.setColor(Color.DARK_GRAY);
                g.drawString(Integer.toString(i), x + 7, y + 21);
                g.setColor(new Color(238, 246, 254));
                g.fillRect(x, y + 26, 90, 40);
                g.setColor(new Color(42, 84, 138));
                g.drawRect(x, y + 26, 90, 40);
                g.setColor(Color.BLACK);
                g.drawString(trim(row.values().get(i), 12), x + 6, y + 51);
                x += 90;
            }
            if (!row.note().isEmpty()) {
                g.setColor(Color.DARK_GRAY);
                g.drawString(row.note(), MARGIN, y + 85);
            }
            y += 120;
        }
    }

    private static void arrow(Graphics2D g, int x1, int y1, int x2, int y2) {
        g.drawLine(x1, y1, x2, y2);
        double angle = Math.atan2(y2 - y1, x2 - x1);
        int length = 8;
        int ax = (int) (x2 - length * Math.cos(angle - Math.PI / 6));
        int ay = (int) (y2 - length * Math.sin(angle - Math.PI / 6));
        int bx = (int) (x2 - length * Math.cos(angle + Math.PI / 6));
        int by = (int) (y2 - length * Math.sin(angle + Math.PI / 6));
        g.fillPolygon(new int[]{x2, ax, bx}, new int[]{y2, ay, by}, 3);
    }

    private static String trim(String value, int max) {
        return value.length() > max ? value.substring(0, max - 3) + "..." : value;
    }
}
