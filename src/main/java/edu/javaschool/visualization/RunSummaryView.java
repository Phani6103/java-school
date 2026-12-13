package edu.javaschool.visualization;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.IntConsumer;

/** The whole run as pictures: thread lifelines, key moments, call tree, exceptions, output and value history. */
final class RunSummaryView extends JScrollPane {
    private final JPanel content = new JPanel();
    private IntConsumer onJump = step -> { };
    private RunSummary summary;
    private int selectedStep;

    RunSummaryView() {
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(Color.WHITE);
        setViewportView(content);
        getVerticalScrollBar().setUnitIncrement(24);
        setBorder(BorderFactory.createEmptyBorder());
    }

    void setOnJump(IntConsumer onJump) {
        this.onJump = onJump;
    }

    RunSummary summary() {
        return summary;
    }

    void show(RunSummary summary, int selectedStep) {
        this.summary = summary;
        this.selectedStep = selectedStep;
        content.removeAll();
        JLabel glance = new JLabel("<html><b>What happened in this run:</b> " + StoryTimeline.escape(summary.glance())
                + "<br><font color='#5c6370'>Click anything below to jump to that moment in the Live view.</font></html>");
        glance.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        glance.setAlignmentX(LEFT_ALIGNMENT);
        content.add(glance);
        content.add(section("Thread lifelines - who ran when (left to right = step order)", new Lifelines(summary)));
        content.add(section("Key moments, in order", moments(summary.moments(), 150)));
        content.add(section("Call tree - who called what, and what each call returned", callTree(summary)));
        content.add(section("Exceptions - where they were thrown and who caught them", exceptions(summary)));
        content.add(section("Output timeline - what was printed, by which thread, at which step",
                moments(summary.prints(), 130)));
        content.add(section("Values over time (numeric variables, one point per change)", new Sparklines(summary)));
        content.add(Box.createVerticalGlue());
        content.revalidate();
        content.repaint();
    }

    private static JComponent section(String title, JComponent body) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(4, 8, 4, 8), BorderFactory.createTitledBorder(title)));
        panel.add(body, BorderLayout.CENTER);
        panel.setAlignmentX(LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height + 4));
        return panel;
    }

    private JComponent moments(List<RunSummary.Moment> moments, int maxHeight) {
        if (moments.isEmpty()) return new JLabel("  Nothing recorded.");
        DefaultListModel<RunSummary.Moment> model = new DefaultListModel<>();
        moments.forEach(model::addElement);
        JList<RunSummary.Moment> list = new JList<>(model);
        list.setCellRenderer((view, moment, index, selected, focus) -> {
            JLabel label = new JLabel("  step " + moment.step() + "   " + moment.text());
            label.setOpaque(true);
            label.setBackground(selected ? new Color(255, 232, 174) : Color.WHITE);
            label.setForeground(moment.kind() == null ? Palette.thread(moment.threadIndex())
                    : Palette.event(moment.kind()));
            return label;
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (index >= 0) onJump.accept(model.get(index).step());
            }
        });
        JScrollPane pane = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setPreferredSize(new Dimension(300, Math.min(maxHeight, 20 * moments.size() + 6)));
        return pane;
    }

    private JComponent exceptions(RunSummary summary) {
        if (summary.exceptions().isEmpty()) {
            return new JLabel("  No exception was thrown in your code or caught by it during this run.");
        }
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Color.WHITE);
        for (RunSummary.Thrown thrown : summary.exceptions()) {
            JLabel label = new JLabel("<html><b><font color='#b02a25'>" + StoryTimeline.escape(thrown.type())
                    + "</font></b> on " + StoryTimeline.escape(thrown.threadName()) + ", step " + thrown.step()
                    + "<br>&nbsp;&nbsp;" + StoryTimeline.escape(thrown.how()) + "</html>");
            label.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
            label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            label.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    onJump.accept(thrown.step());
                }
            });
            panel.add(label);
        }
        return panel;
    }

    private JComponent callTree(RunSummary summary) {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Calls into your methods, by thread");
        summary.callTrees().values().forEach(node -> root.add(toTree(node)));
        JTree tree = new JTree(new DefaultTreeModel(root));
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                Component c = super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
                Object user = ((DefaultMutableTreeNode) value).getUserObject();
                if (user instanceof RunSummary.CallNode node) {
                    setText(node.text());
                    setForeground(node.exception ? Palette.ERROR : Color.BLACK);
                }
                setIcon(null);
                return c;
            }
        });
        for (int i = 0; i < tree.getRowCount() && i < 400; i++) tree.expandRow(i);
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                var path = tree.getPathForLocation(event.getX(), event.getY());
                if (path != null && ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject()
                        instanceof RunSummary.CallNode node) {
                    onJump.accept(node.step);
                }
            }
        });
        JScrollPane pane = new JScrollPane(tree);
        pane.setPreferredSize(new Dimension(300, Math.min(260, 18 * Math.max(4, tree.getRowCount()) + 8)));
        return pane;
    }

    private static DefaultMutableTreeNode toTree(RunSummary.CallNode node) {
        DefaultMutableTreeNode result = new DefaultMutableTreeNode(node);
        node.children.forEach(child -> result.add(toTree(child)));
        return result;
    }

    private final class Lifelines extends JComponent {
        private static final int LEFT = 160;
        private static final int LANE = 36;
        private static final int TOP = 30;
        private final RunSummary data;

        Lifelines(RunSummary data) {
            this.data = data;
            setPreferredSize(new Dimension(600, TOP + data.lifelines().size() * LANE + 12));
            setToolTipText("");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    onJump.accept(stepAt(event.getX()));
                }
            });
        }

        private int x(int step) {
            int span = Math.max(1, data.lastStep() - data.firstStep());
            return LEFT + (int) ((long) (step - data.firstStep()) * (getWidth() - LEFT - 24) / span);
        }

        private int stepAt(int x) {
            int span = Math.max(1, data.lastStep() - data.firstStep());
            double fraction = (x - LEFT) / (double) Math.max(1, getWidth() - LEFT - 24);
            return data.firstStep() + (int) Math.round(Math.max(0, Math.min(1, fraction)) * span);
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int lane = (event.getY() - TOP) / LANE;
            if (lane < 0 || lane >= data.lifelines().size()) return null;
            RunSummary.Mark best = null;
            int distance = 9;
            for (RunSummary.Mark mark : data.lifelines().get(lane).marks()) {
                int d = Math.abs(x(mark.step()) - event.getX());
                if (d < distance) {
                    distance = d;
                    best = mark;
                }
            }
            return best == null ? null : "step " + best.step() + ": " + best.text();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                int lx = LEFT;
                lx = legend(g, lx, "call", RuntimeEvent.Kind.CALL);
                lx = legend(g, lx + 14, "print", RuntimeEvent.Kind.PRINTED);
                legend(g, lx + 14, "exception", RuntimeEvent.Kind.EXCEPTION);
                for (RunSummary.Lifeline line : data.lifelines()) {
                    int y = TOP + line.index() * LANE;
                    Color color = Palette.thread(line.index());
                    g.setColor(Color.BLACK);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
                    clip(g, line.name(), 8, y + 22, LEFT - 16);
                    int x1 = x(line.firstStep());
                    int x2 = Math.max(x1 + 6, x(line.lastStep()));
                    g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 60));
                    g.fillRoundRect(x1, y + 12, x2 - x1, 14, 10, 10);
                    g.setColor(color);
                    g.drawRoundRect(x1, y + 12, x2 - x1, 14, 10, 10);
                    for (RunSummary.Mark mark : line.marks()) mark(g, mark, x(mark.step()), y + 19);
                    if (line.ended()) {
                        g.setColor(Palette.SELECTED);
                        g.fillRect(x2, y + 8, 3, 22);
                    }
                }
                if (selectedStep >= data.firstStep()) {
                    int x = x(Math.min(selectedStep, data.lastStep()));
                    g.setColor(Palette.SELECTED);
                    g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                            new float[]{4f, 3f}, 0f));
                    g.drawLine(x, TOP - 4, x, getHeight() - 4);
                }
            } finally {
                g.dispose();
            }
        }

        private int legend(Graphics2D g, int x, String text, RuntimeEvent.Kind kind) {
            mark(g, new RunSummary.Mark(0, kind, ""), x + 4, 14);
            g.setColor(Color.DARK_GRAY);
            g.drawString(text, x + 12, 18);
            return x + 14 + g.getFontMetrics().stringWidth(text);
        }

        private void mark(Graphics2D g, RunSummary.Mark mark, int x, int y) {
            g.setColor(Palette.event(mark.kind()));
            switch (mark.kind()) {
                case EXCEPTION -> g.fillPolygon(new int[]{x, x + 7, x, x - 7}, new int[]{y - 8, y, y + 8, y}, 4);
                case PRINTED -> g.fillOval(x - 4, y - 4, 8, 8);
                case CALL -> g.fillRect(x - 3, y - 3, 6, 6);
                default -> { }
            }
        }

        private void clip(Graphics2D g, String text, int x, int y, int width) {
            FontMetrics metrics = g.getFontMetrics();
            int end = text.length();
            while (end > 1 && metrics.stringWidth(end == text.length() ? text : text.substring(0, end) + "...") > width) end--;
            g.drawString(end == text.length() ? text : text.substring(0, end) + "...", x, y);
        }
    }

    private final class Sparklines extends JComponent {
        private static final int CELL_W = 230;
        private static final int CELL_H = 86;
        private final RunSummary data;

        Sparklines(RunSummary data) {
            this.data = data;
            int cols = 3;
            int rows = Math.max(1, (data.series().size() + cols - 1) / cols);
            setPreferredSize(new Dimension(CELL_W * cols, data.series().isEmpty() ? 28 : rows * CELL_H + 4));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    int index = event.getY() / CELL_H * 3 + event.getX() / CELL_W;
                    if (index < data.series().size()) {
                        double fraction = (event.getX() % CELL_W - 8) / (double) (CELL_W - 16);
                        int span = Math.max(1, data.lastStep() - data.firstStep());
                        onJump.accept(data.firstStep() + (int) Math.round(Math.max(0, Math.min(1, fraction)) * span));
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (data.series().isEmpty()) {
                    g.setColor(Palette.CONCEPT);
                    g.drawString("No numeric variable changed value during this run.", 8, 18);
                    return;
                }
                int span = Math.max(1, data.lastStep() - data.firstStep());
                for (int i = 0; i < data.series().size(); i++) {
                    RunSummary.Series series = data.series().get(i);
                    int cx = i % 3 * CELL_W;
                    int cy = i / 3 * CELL_H;
                    double min = Double.MAX_VALUE;
                    double max = -Double.MAX_VALUE;
                    for (double[] point : series.points()) {
                        min = Math.min(min, point[1]);
                        max = Math.max(max, point[1]);
                    }
                    double range = Math.max(1e-9, max - min);
                    g.setColor(Color.BLACK);
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
                    g.drawString(series.name() + "  (" + series.threadName() + ")", cx + 8, cy + 14);
                    g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
                    g.setColor(Palette.CONCEPT);
                    g.drawString("max " + format(max), cx + 8, cy + 27);
                    g.drawString("min " + format(min), cx + 8, cy + CELL_H - 6);
                    int px = 0;
                    int py = 0;
                    g.setColor(Palette.thread(series.threadIndex()));
                    g.setStroke(new BasicStroke(1.8f));
                    boolean first = true;
                    for (double[] point : series.points()) {
                        int x = cx + 70 + (int) ((point[0] - data.firstStep()) / span * (CELL_W - 84));
                        int y = cy + CELL_H - 12 - (int) ((point[1] - min) / range * (CELL_H - 44));
                        if (!first) {
                            g.drawLine(px, py, x, py);
                            g.drawLine(x, py, x, y);
                        }
                        g.fillOval(x - 3, y - 3, 6, 6);
                        px = x;
                        py = y;
                        first = false;
                    }
                    g.drawLine(px, py, cx + CELL_W - 14, py);
                    g.setStroke(new BasicStroke(1f));
                    if (selectedStep >= data.firstStep()) {
                        int x = cx + 70 + (int) ((double) (selectedStep - data.firstStep()) / span * (CELL_W - 84));
                        g.setColor(Palette.SELECTED);
                        g.drawLine(x, cy + 18, x, cy + CELL_H - 8);
                    }
                }
            } finally {
                g.dispose();
            }
        }

        private String format(double value) {
            return value == Math.rint(value) ? Long.toString((long) value) : String.format("%.2f", value);
        }
    }
}
