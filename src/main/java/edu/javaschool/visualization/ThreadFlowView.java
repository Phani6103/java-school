package edu.javaschool.visualization;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shows the recorded order of source stops in separate thread lanes. */
final class ThreadFlowView extends JPanel {
    private static final int MARGIN = 20;
    private static final int LANE_WIDTH = 260;
    private static final int CARD_WIDTH = 220;
    private static final int CARD_HEIGHT = 48;
    private static final int ROW_HEIGHT = 76;
    private static final int TOP = 35;
    private static final Color SELECTED_COLOR = new Color(202, 111, 21);

    record Lane(long id, String name, boolean main) { }
    record Entry(TraceEngine.Step step, int lane, String source) { }
    record Flow(List<Lane> lanes, List<Entry> entries, boolean ended, boolean earlierDiscarded) {
        static Flow from(List<TraceEngine.Step> steps, long mainId, String mainName,
                         String target, List<String> source, boolean ended) {
            if (steps.isEmpty()) return new Flow(List.of(), List.of(), ended, false);
            Map<Long, String> names = new LinkedHashMap<>();
            names.put(mainId, mainName);
            for (TraceEngine.Step step : steps) names.put(step.threadId(), step.threadName());
            List<Lane> lanes = new ArrayList<>();
            Map<Long, Integer> positions = new LinkedHashMap<>();
            Map<String, Integer> ordinals = new LinkedHashMap<>();
            Map<String, Integer> counts = new LinkedHashMap<>();
            names.values().forEach(name -> counts.merge(name, 1, Integer::sum));
            for (Map.Entry<Long, String> name : names.entrySet()) {
                positions.put(name.getKey(), lanes.size());
                String label = name.getValue();
                if (counts.get(label) > 1) {
                    int ordinal = ordinals.merge(name.getValue(), 1, Integer::sum);
                    label += " (" + ordinal + ")";
                }
                lanes.add(new Lane(name.getKey(), label, name.getKey() == mainId));
            }
            List<Entry> entries = new ArrayList<>();
            for (TraceEngine.Step step : steps) {
                boolean sameSource = step.className().equals(target) || step.className().startsWith(target + "$");
                String line = sameSource && step.line() > 0 && step.line() <= source.size()
                        ? source.get(step.line() - 1).strip() : "(source not displayed)";
                entries.add(new Entry(step, positions.get(step.threadId()), line));
            }
            return new Flow(List.copyOf(lanes), List.copyOf(entries), ended, steps.getFirst().number() > 1);
        }
    }

    private final Canvas canvas = new Canvas();
    private final LaneHeader header = new LaneHeader();
    private final JPanel lesson = new JPanel();
    private final JLabel lessonInput = new JLabel();
    private final JLabel lessonRecovery = new JLabel();
    private final JLabel lessonHandle = new JLabel();
    private final JLabel lessonObserve = new JLabel();
    private java.util.function.IntConsumer onSelect = number -> { };
    private final Timer timer;
    private Flow flow = new Flow(List.of(), List.of(), false, false);
    private FutureLesson.Comparison lastComparison;
    private Point from;
    private Point to;
    private long animationStart;
    private int animationMillis;
    private double progress = 1;

    ThreadFlowView() {
        super(new BorderLayout());
        lesson.setLayout(new BoxLayout(lesson, BoxLayout.Y_AXIS));
        lesson.setBorder(BorderFactory.createTitledBorder("CompletableFuture comparison (this example)"));
        lesson.add(lessonInput);
        lesson.add(new JLabel("  Each branch starts from the same input; they are not chained."));
        lesson.add(lessonRecovery);
        lesson.add(new JLabel("  On failure, return a fallback; on success, this callback is skipped."));
        lesson.add(lessonHandle);
        lesson.add(new JLabel("  Receives value or error; its return value becomes the new result."));
        lesson.add(lessonObserve);
        lesson.add(new JLabel("  Observes either outcome; it preserves it unless the callback throws."));
        lesson.setVisible(false);
        JPanel top = new JPanel(new BorderLayout());
        top.add(lesson, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(canvas);
        scroll.setColumnHeaderView(header);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, BorderLayout.CENTER);
        timer = new Timer(25, event -> advanceAnimation());
    }

    private void advanceAnimation() {
        progress = Math.min(1, (System.nanoTime() - animationStart) / (animationMillis * 1_000_000.0));
        if (progress >= 1) {
            timer.stop();
            clearLessonHighlights();
        }
        canvas.repaint();
    }

    void showSteps(List<TraceEngine.Step> steps, long mainId, String mainName,
                   String target, List<String> source, boolean ended, int delayMillis) {
        int previous = flow.entries().isEmpty() ? -1 : flow.entries().getLast().step().number();
        boolean wasEnded = flow.ended();
        flow = Flow.from(steps, mainId, mainName, target, source, ended);
        var comparison = steps.isEmpty() ? java.util.Optional.<FutureLesson.Comparison>empty()
                : FutureLesson.from(target, steps.getLast().values());
        lesson.setVisible(comparison.isPresent());
        comparison.ifPresent(value -> {
            setOutcome(lessonInput, "Shared input", value.input());
            setOutcome(lessonRecovery, "exceptionally", value.exceptionally());
            setOutcome(lessonHandle, "handle", value.handle());
            setOutcome(lessonObserve, "whenComplete", value.whenComplete());
        });
        clearLessonHighlights();
        FutureLesson.Comparison priorComparison = lastComparison;
        lastComparison = comparison.orElse(null);
        int width = Math.max(540, MARGIN * 2 + flow.lanes().size() * LANE_WIDTH);
        int height = Math.max(190, TOP + flow.entries().size() * ROW_HEIGHT + (ended ? 80 : 35));
        canvas.setPreferredSize(new Dimension(width, height));
        header.setPreferredSize(new Dimension(width, 65));
        canvas.revalidate();
        header.revalidate();
        header.repaint();
        if (!flow.entries().isEmpty()) {
            int current = flow.entries().getLast().step().number();
            int currentIndex = flow.entries().size() - 1;
            if (current != previous || (ended && !wasEnded)) {
                timer.stop();
                progress = 1;
                if (current != previous && currentIndex > 0
                        && flow.entries().get(currentIndex - 1).step().number() == previous
                        && delayMillis > 0) {
                    Rectangle prior = card(currentIndex - 1);
                    Rectangle next = card(currentIndex);
                    from = new Point(prior.x + prior.width / 2, prior.y + prior.height);
                    to = new Point(next.x + next.width / 2, next.y);
                    animationMillis = Math.min(300, Math.max(50, delayMillis / 2));
                    animationStart = System.nanoTime();
                    progress = 0;
                    if (priorComparison != null && lastComparison != null) {
                        highlightChanged(lessonInput, priorComparison.input(), lastComparison.input());
                        highlightChanged(lessonRecovery, priorComparison.exceptionally(), lastComparison.exceptionally());
                        highlightChanged(lessonHandle, priorComparison.handle(), lastComparison.handle());
                        highlightChanged(lessonObserve, priorComparison.whenComplete(), lastComparison.whenComplete());
                    }
                    timer.start();
                }
                Rectangle selected = card(currentIndex);
                if (ended) selected.height += 70;
                SwingUtilities.invokeLater(() -> {
                    if (!flow.entries().isEmpty() && flow.entries().getLast().step().number() == current) {
                        canvas.scrollRectToVisible(selected);
                    }
                });
            }
        }
        canvas.repaint();
    }

    void stop() {
        timer.stop();
    }

    void setOnSelect(java.util.function.IntConsumer onSelect) {
        this.onSelect = onSelect;
    }

    private static void setOutcome(JLabel label, String name, FutureLesson.Outcome outcome) {
        String state = switch (outcome.state()) {
            case NOT_VISIBLE -> "NOT VISIBLE";
            case PENDING -> "PENDING";
            case SUCCEEDED -> "SUCCESS";
            case FAILED -> "FAILED";
            case UNAVAILABLE -> "UNKNOWN";
        };
        label.setText(name + "  ->  " + state + "  " + outcome.detail());
        label.setToolTipText(label.getText());
        label.setForeground(switch (outcome.state()) {
            case SUCCEEDED -> new Color(25, 112, 71);
            case FAILED -> new Color(162, 46, 39);
            default -> Color.DARK_GRAY;
        });
    }

    private static void highlightChanged(JLabel label, FutureLesson.Outcome before, FutureLesson.Outcome after) {
        if (!before.equals(after)) {
            label.setOpaque(true);
            label.setBackground(new Color(255, 232, 174));
        }
    }

    private void clearLessonHighlights() {
        for (JLabel label : List.of(lessonInput, lessonRecovery, lessonHandle, lessonObserve)) {
            label.setOpaque(false);
            label.repaint();
        }
    }

    private Rectangle card(int index) {
        Entry entry = flow.entries().get(index);
        return new Rectangle(MARGIN + entry.lane() * LANE_WIDTH, TOP + index * ROW_HEIGHT,
                CARD_WIDTH, CARD_HEIGHT);
    }

    private final class LaneHeader extends JComponent {
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
                long selected = flow.entries().isEmpty() ? -1 : flow.entries().getLast().step().threadId();
                for (int i = 0; i < flow.lanes().size(); i++) {
                    Lane lane = flow.lanes().get(i);
                    int x = MARGIN + i * LANE_WIDTH;
                    g.setColor(Palette.thread(i));
                    g.drawString(lane.main() ? "MAIN THREAD" : "THREAD", x + 6, 19);
                    g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
                    drawClipped(g, lane.name(), x + 6, 37, CARD_WIDTH - 12);
                    if (lane.id() == selected) {
                        g.setColor(SELECTED_COLOR);
                        g.drawString("Selected step", x + 6, 54);
                    }
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
                }
            } finally {
                g.dispose();
            }
        }
    }

    private final class Canvas extends JPanel {
        Canvas() {
            setBackground(Color.WHITE);
            setToolTipText("");
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    int index = (event.getY() - TOP) / ROW_HEIGHT;
                    if (index >= 0 && index < flow.entries().size() && card(index).contains(event.getPoint())) {
                        onSelect.accept(flow.entries().get(index).step().number());
                    }
                }
            });
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            int index = (event.getY() - TOP) / ROW_HEIGHT;
            if (index < 0 || index >= flow.entries().size() || !card(index).contains(event.getPoint())) return null;
            Entry entry = flow.entries().get(index);
            return "Step " + entry.step().number() + " | " + entry.step().threadName()
                    + " | line " + entry.step().line() + " | " + entry.source();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
                if (flow.entries().isEmpty()) {
                    g.setColor(Color.DARK_GRAY);
                    g.drawString("Waiting for the first source step...", MARGIN, TOP);
                    return;
                }
                g.setColor(Color.DARK_GRAY);
                g.drawString(flow.earlierDiscarded()
                        ? "Earlier steps are no longer in the replay history." : "Trace starts", MARGIN, 20);
                Rectangle clip = g.getClipBounds();
                int first = Math.max(0, (clip.y - TOP) / ROW_HEIGHT - 1);
                int last = Math.min(flow.entries().size() - 1, (clip.y + clip.height - TOP) / ROW_HEIGHT + 1);
                for (int i = Math.max(1, first); i <= last; i++) drawConnection(g, card(i - 1), card(i));
                for (int i = first; i <= last; i++) drawCard(g, i);
                if (flow.ended()) {
                    Rectangle lastCard = card(flow.entries().size() - 1);
                    int x = lastCard.x + lastCard.width / 2;
                    int y = lastCard.y + CARD_HEIGHT;
                    g.setColor(Color.DARK_GRAY);
                    g.drawLine(x, y, x, y + 20);
                    g.drawRoundRect(x - 55, y + 20, 110, 26, 10, 10);
                    g.drawString("Trace ended", x - 35, y + 38);
                }
                if (progress < 1 && from != null && to != null) {
                    Point dot = pointOnPath(from, to, progress);
                    g.setColor(SELECTED_COLOR);
                    g.fillOval(dot.x - 6, dot.y - 6, 12, 12);
                }
            } finally {
                g.dispose();
            }
        }

        private void drawCard(Graphics2D g, int index) {
            Entry entry = flow.entries().get(index);
            Rectangle box = card(index);
            boolean selected = index == flow.entries().size() - 1;
            Color color = Palette.thread(entry.lane());
            g.setColor(selected ? new Color(255, 242, 216) : new Color(241, 247, 252));
            g.fillRoundRect(box.x, box.y, box.width, box.height, 12, 12);
            g.setColor(selected ? SELECTED_COLOR : color);
            g.setStroke(new BasicStroke(selected ? 2f : 1f));
            g.drawRoundRect(box.x, box.y, box.width, box.height, 12, 12);
            g.setStroke(new BasicStroke(1f));
            g.drawString("Step " + entry.step().number() + "  |  Line " + entry.step().line(), box.x + 9, box.y + 17);
            g.setColor(Color.BLACK);
            drawClipped(g, entry.source(), box.x + 9, box.y + 36, box.width - 18);
        }
    }

    private static void drawConnection(Graphics2D g, Rectangle prior, Rectangle next) {
        int x1 = prior.x + prior.width / 2;
        int y1 = prior.y + prior.height;
        int x2 = next.x + next.width / 2;
        int y2 = next.y;
        int middle = (y1 + y2) / 2;
        g.setColor(new Color(137, 147, 159));
        g.drawLine(x1, y1, x1, middle);
        g.drawLine(x1, middle, x2, middle);
        g.drawLine(x2, middle, x2, y2 - 3);
        g.fillPolygon(new int[]{x2, x2 - 4, x2 + 4}, new int[]{y2, y2 - 7, y2 - 7}, 3);
    }

    private static Point pointOnPath(Point from, Point to, double progress) {
        int middle = (from.y + to.y) / 2;
        double first = middle - from.y;
        double horizontal = Math.abs(to.x - from.x);
        double last = to.y - middle;
        double distance = progress * (first + horizontal + last);
        if (distance <= first) return new Point(from.x, from.y + (int) distance);
        distance -= first;
        if (distance <= horizontal) {
            return new Point(from.x + (int) (Math.signum(to.x - from.x) * distance), middle);
        }
        return new Point(to.x, middle + (int) (distance - horizontal));
    }

    private static void drawClipped(Graphics2D g, String text, int x, int y, int width) {
        FontMetrics metrics = g.getFontMetrics();
        int end = text.length();
        while (end > 0 && metrics.stringWidth(end == text.length() ? text : text.substring(0, end) + "...") > width) {
            end--;
        }
        g.drawString(end == text.length() ? text : text.substring(0, end) + "...", x, y);
    }
}
