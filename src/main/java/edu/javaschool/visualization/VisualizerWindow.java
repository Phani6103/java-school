package edu.javaschool.visualization;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Live stepping and replay of previously captured states. */
final class VisualizerWindow implements TraceEngine.Listener {
    private static final int HISTORY_LIMIT = 2000;
    private static final int CHART_LIMIT = 1000;

    private final String target;
    private final List<String> lines;
    private final TraceEngine engine;
    private final PlaybackControl playback;
    private final TraceHistory history = new TraceHistory(HISTORY_LIMIT);
    private final AnimationPage flow = new AnimationPage();
    private List<RuntimeEvent> trailingEvents = List.of();
    private final StructureViews structures = new StructureViews();
    private final JTextArea source;
    private final JTextArea output = new JTextArea();
    private final DefaultTableModel vars = new DefaultTableModel(new Object[]{"Variable", "Value"}, 0);
    private final XYSeriesCollection dataset = new XYSeriesCollection();
    private final Map<String, XYSeries> series = new LinkedHashMap<>();
    private final JLabel status = new JLabel("Starting...");
    private final JButton play = new JButton("Play");
    private final JButton previous = new JButton("Previous");
    private final JButton next = new JButton("Next");
    private final JButton latest = new JButton("Latest");
    private final JSlider speed;
    private Timer replayTimer;
    private Object highlight;
    private int chartStep = -1;
    private boolean playing;
    private boolean finished;
    private JFrame frame;
    private long mainThreadId;
    private String mainThreadName;

    VisualizerWindow(String target, Path sourceFile, TraceEngine engine, int delay) throws Exception {
        this.target = target;
        this.engine = engine;
        this.lines = Files.exists(sourceFile) ? Files.readAllLines(sourceFile) : List.of();
        this.source = new JTextArea(lines.isEmpty() ? "Source not found: " + sourceFile : String.join("\n", lines));
        this.speed = new JSlider(0, 1500, delay);
        this.playback = new PlaybackControl(speed.getValue());
    }

    void open(boolean autoPlay) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            source.setEditable(false);
            source.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
            output.setEditable(false);
            output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            flow.setOnSelect(number -> {
                pause();
                history.selectNearest(number);
                render();
            });
            JLabel delayValue = new JLabel(speed.getValue() + " ms");
            replayTimer = new Timer(Math.max(1, speed.getValue()), event -> advanceReplay());
            speed.addChangeListener(event -> {
                playback.setDelayMillis(speed.getValue());
                replayTimer.setDelay(Math.max(1, speed.getValue()));
                delayValue.setText(speed.getValue() + " ms");
            });
            previous.addActionListener(event -> {
                pause();
                if (history.canPrevious()) {
                    history.previous();
                    render();
                }
            });
            next.addActionListener(event -> {
                if (history.canNext()) {
                    history.next();
                    render();
                } else if (!finished) {
                    playback.next();
                }
            });
            latest.addActionListener(event -> {
                history.latest();
                replayTimer.stop();
                if (playing && !finished) playback.play();
                else if (finished) pause();
                render();
            });
            play.addActionListener(event -> {
                if (playing) pause();
                else start();
            });

            JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
            bar.add(play);
            bar.add(previous);
            bar.add(next);
            bar.add(latest);
            bar.add(new JLabel("Delay per step (ms):"));
            bar.add(speed);
            bar.add(delayValue);
            JPanel controls = new JPanel(new BorderLayout());
            controls.add(bar, BorderLayout.NORTH);
            controls.add(status, BorderLayout.SOUTH);

            JTabbedPane views = new JTabbedPane();
            views.addTab("Animation", flow);
            views.addTab("Variables", new JScrollPane(new JTable(vars)));
            structures.addTabs(views);
            views.addTab("Chart", new ChartPanel(ChartFactory.createXYLineChart(
                    "Numeric variables per step", "step", "value", dataset)));
            views.addTab("Output (live)", new JScrollPane(output));
            JSplitPane content = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(source), views);
            JPanel top = new JPanel(new BorderLayout());
            top.add(controls, BorderLayout.NORTH);
            top.add(content, BorderLayout.CENTER);

            frame = new JFrame("Java School Live Tracer - " + target);
            frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            frame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    replayTimer.stop();
                    flow.stop();
                    playback.close();
                    engine.stop();
                }
            });
            frame.setContentPane(top);
            frame.setSize(1500, 900);
            frame.setVisible(true);
            content.setDividerLocation(420);
            updateButtons();
            if (autoPlay) start();
        });
    }

    AnimationPage animation() { return flow; }

    void close() {
        SwingUtilities.invokeLater(() -> {
            if (frame != null) frame.dispose();
        });
    }

    @Override
    public boolean wantsSnapshots() { return true; }

    @Override
    public void onStep(TraceEngine.Step step) {
        try {
            SwingUtilities.invokeAndWait(() -> {
                if (history.isEmpty()) {
                    mainThreadId = step.threadId();
                    mainThreadName = step.threadName();
                }
                int displayedStep = history.isEmpty() ? -1 : history.current().number();
                history.add(step);
                if (displayedStep != history.current().number()) render();
                else updateButtons();
            });
            playback.awaitAdvance();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Playback interrupted", e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Could not update the visualizer", e.getCause());
        }
    }

    @Override
    public void onOutput(String text) {
        SwingUtilities.invokeLater(() -> output.append(text));
    }

    @Override
    public void onTrailingEvents(List<RuntimeEvent> events) {
        SwingUtilities.invokeLater(() -> trailingEvents = events);
    }

    @Override
    public void onEnd() {
        SwingUtilities.invokeLater(() -> {
            finished = true;
            if (!history.canNext()) pause();
            if (!history.isEmpty()) render();
            else status.setText("Finished without a trace");
        });
    }

    void showError(Exception error) {
        SwingUtilities.invokeLater(() -> {
            finished = true;
            pause();
            status.setText("Error: " + error.getMessage());
            JOptionPane.showMessageDialog(null, error.toString(), "Visualizer error", JOptionPane.ERROR_MESSAGE);
        });
    }

    private void start() {
        if (finished && !history.canNext()) return;
        playing = true;
        if (!history.isEmpty() && history.canNext()) replayTimer.start();
        else playback.play();
        updateButtons();
    }

    private void pause() {
        playing = false;
        replayTimer.stop();
        playback.pause();
        updateButtons();
    }

    private void advanceReplay() {
        if (history.canNext()) {
            history.next();
            render();
        }
        if (!history.canNext()) {
            replayTimer.stop();
            if (finished) pause();
            else playback.play();
        }
    }

    private void render() {
        TraceEngine.Step step = history.current();
        flow.show(history.all(), history.currentIndex(), trailingEvents, finished, mainThreadId, mainThreadName,
                target, lines, speed.getValue());
        vars.setRowCount(0);
        step.locals().forEach((key, value) -> vars.addRow(new Object[]{key, value}));
        structures.show(step.values(), step.threadName());
        updateChart(step);
        try {
            var highlighter = source.getHighlighter();
            if (highlight != null) highlighter.removeHighlight(highlight);
            int line = step.line() - 1;
            boolean sameSource = step.className().equals(target) || step.className().startsWith(target + "$");
            if (sameSource && line >= 0 && line < lines.size()) {
                highlight = highlighter.addHighlight(source.getLineStartOffset(line), source.getLineEndOffset(line),
                        new DefaultHighlighter.DefaultHighlightPainter(Color.YELLOW));
                source.setCaretPosition(source.getLineStartOffset(line));
            }
        } catch (BadLocationException e) {
            throw new IllegalStateException("Could not highlight the current line", e);
        }
        updateButtons();
    }

    private void updateChart(TraceEngine.Step step) {
        if (chartStep == step.number()) return;
        if (chartStep + 1 != step.number()) {
            dataset.removeAllSeries();
            series.clear();
            List<TraceEngine.Step> shown = history.throughCurrent();
            for (int i = Math.max(0, shown.size() - CHART_LIMIT); i < shown.size(); i++) {
                addChartStep(shown.get(i));
            }
        } else {
            addChartStep(step);
        }
        chartStep = step.number();
    }

    private void addChartStep(TraceEngine.Step step) {
        step.numbers().forEach((name, value) -> {
            XYSeries xs = series.computeIfAbsent(name, key -> {
                XYSeries created = new XYSeries(key);
                created.setMaximumItemCount(CHART_LIMIT);
                dataset.addSeries(created);
                return created;
            });
            xs.add(step.number(), value);
        });
    }

    private void updateButtons() {
        play.setText(playing ? "Pause" : "Play");
        play.setEnabled(playing || !finished || history.canNext());
        previous.setEnabled(history.canPrevious());
        next.setEnabled(!playing && !history.isEmpty() && (history.canNext() || !finished));
        latest.setEnabled(!history.isEmpty() && history.canNext());
        if (!history.isEmpty()) {
            String mode = history.canNext() ? (playing ? "REPLAYING" : "REPLAY PAUSED")
                    : finished ? "FINISHED" : playing ? "PLAYING" : "PAUSED";
            TraceEngine.Step step = history.current();
            status.setText(statusText(step, mode, target));
            status.setToolTipText(step.className() + "." + step.method() + ":" + step.line());
        }
    }

    static String statusText(TraceEngine.Step step, String mode, String target) {
        String className = step.className();
        String shortName = className.substring(className.lastIndexOf('.') + 1);
        String method = step.method();
        int lastDollar = method.lastIndexOf('$');
        if (method.startsWith("lambda$") && lastDollar > "lambda$".length()) {
            method = "lambda in " + method.substring("lambda$".length(), lastDollar);
        }
        boolean sameSource = className.equals(target) || className.startsWith(target + "$");
        return mode + " | Step " + step.number() + " | Thread: " + step.threadName()
                + (mode.equals("FINISHED") ? " | Last recorded: " : " | Next: ")
                + shortName + "." + method + " (line " + step.line() + ")"
                + (sameSource ? "" : " - source not shown");
    }
}
