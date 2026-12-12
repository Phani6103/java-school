package edu.javaschool.visualization;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.BadLocationException;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Line-by-line live visualizer.
 * Usage: LiveTracer [--console] [--play] [--delay=ms] className|--source=file
 * The window starts paused; use Next or Play to advance.
 */
public class LiveTracer {

    public static void main(String[] args) throws Exception {
        boolean console = GraphicsEnvironment.isHeadless();
        boolean autoPlay = false;
        int delay = 400;
        String target = null;
        Path selectedSource = null;
        for (String a : args) {
            if (a.equals("--console")) console = true;
            else if (a.equals("--play")) autoPlay = true;
            else if (a.startsWith("--delay=")) delay = Integer.parseInt(a.substring(8));
            else if (a.startsWith("--source=")) selectedSource = Path.of(a.substring(9));
            else target = a;
        }
        if ((target == null) == (selectedSource == null)) {
            throw new IllegalArgumentException(
                    "Specify one class name or --source=<Java file>, not both.");
        }
        String classpath = System.getProperty("java.class.path");
        if (selectedSource != null) {
            try (SourceProgram program = SourceProgram.compile(selectedSource, Path.of(""), classpath)) {
                if (console) runConsole(program.mainClass(), program.classpath(classpath), delay);
                else runWindow(program.mainClass(), program.classpath(classpath), delay, selectedSource, autoPlay);
            }
        } else {
            Path source = Path.of("src/main/java", target.replace('.', '/') + ".java");
            if (console) runConsole(target, classpath, delay);
            else runWindow(target, classpath, delay, source, autoPlay);
        }
    }

    private static void runConsole(String target, String classpath, int delay) throws Exception {
        new TraceEngine().run(target, classpath, new TraceEngine.Listener() {
            public void onStep(TraceEngine.Step s) {
                System.out.printf("#%-3d [%s] %s.%s:%d %s%n", s.number(), s.threadName(),
                        s.className(), s.method(), s.line(), s.locals());
                sleep(delay);
            }
            public void onOutput(String t) {
                for (String l : t.split("\n")) System.out.println("      | " + l);
            }
            public void onEnd() { System.out.println("--- program finished ---"); }
        });
    }

    private static void runWindow(String target, String classpath, int initialDelay, Path sourceFile,
                                  boolean autoPlay) throws Exception {
        List<String> lines = Files.exists(sourceFile) ? Files.readAllLines(sourceFile) : List.of();

        JTextArea source = new JTextArea(lines.isEmpty()
                ? "Source not found: " + sourceFile
                : String.join("\n", lines));
        source.setEditable(false);
        source.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        DefaultTableModel vars = new DefaultTableModel(new Object[]{"Variable", "Value"}, 0);
        JTextArea output = new JTextArea();
        output.setEditable(false);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        Map<String, XYSeries> series = new LinkedHashMap<>();
        XYSeriesCollection dataset = new XYSeriesCollection();
        JFreeChart chart = ChartFactory.createXYLineChart("Numeric variables per step", "step", "value", dataset);
        JSlider speed = new JSlider(0, 1500, initialDelay);
        JLabel status = new JLabel("starting...");
        TraceEngine engine = new TraceEngine();
        PlaybackControl playback = new PlaybackControl(speed.getValue());
        JButton play = new JButton("Play");
        JButton next = new JButton("Next");
        boolean[] playing = {false};
        play.addActionListener(event -> {
            playing[0] = !playing[0];
            play.setText(playing[0] ? "Pause" : "Play");
            next.setEnabled(!playing[0]);
            if (playing[0]) playback.play();
            else playback.pause();
        });
        next.addActionListener(event -> playback.next());
        speed.addChangeListener(event -> playback.setDelayMillis(speed.getValue()));

        JPanel top = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bar.add(play);
        bar.add(next);
        bar.add(new JLabel("Delay per line (ms):"));
        bar.add(speed);
        bar.add(status);
        top.add(bar, BorderLayout.NORTH);

        JSplitPane right = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(new JTable(vars)),
                new JSplitPane(JSplitPane.VERTICAL_SPLIT, new ChartPanel(chart), new JScrollPane(output)));
        JSplitPane main = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(source), right);
        top.add(main, BorderLayout.CENTER);

        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("Java School Live Tracer - " + target);
            f.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            f.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    playback.close();
                    engine.stop();
                }
            });
            f.setContentPane(top);
            f.setSize(1300, 800);
            f.setVisible(true);
            main.setDividerLocation(600);
            right.setDividerLocation(200);
            if (autoPlay) {
                playing[0] = true;
                play.setText("Pause");
                next.setEnabled(false);
                playback.play();
            }
        });

        try {
            engine.run(target, classpath, new TraceEngine.Listener() {
                Object tag;

                public void onStep(TraceEngine.Step s) {
                    try {
                        SwingUtilities.invokeAndWait(() -> {
                            status.setText("step " + s.number() + "  [" + s.threadName() + "] "
                                    + s.className() + "." + s.method() + "() line " + s.line());
                            vars.setRowCount(0);
                            s.locals().forEach((k, v) -> vars.addRow(new Object[]{k, v}));
                            s.numbers().forEach((k, v) -> {
                                XYSeries xs = series.computeIfAbsent(k, n -> {
                                    XYSeries created = new XYSeries(n);
                                    created.setMaximumItemCount(1000);
                                    dataset.addSeries(created);
                                    return created;
                                });
                                xs.add(s.number(), v);
                            });
                            try {
                                var h = source.getHighlighter();
                                if (tag != null) h.removeHighlight(tag);
                                int l = s.line() - 1;
                                boolean sameSource = s.className().equals(target)
                                        || s.className().startsWith(target + "$");
                                if (sameSource && l >= 0 && l < lines.size()) {
                                    tag = h.addHighlight(source.getLineStartOffset(l), source.getLineEndOffset(l),
                                            new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(Color.YELLOW));
                                    source.setCaretPosition(source.getLineStartOffset(l));
                                }
                            } catch (BadLocationException e) {
                                throw new IllegalStateException("Could not highlight the current line", e);
                            }
                        });
                        playback.awaitAdvance();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Playback interrupted", e);
                    } catch (InvocationTargetException e) {
                        throw new IllegalStateException("Could not update the visualizer", e.getCause());
                    }
                }

                public void onOutput(String t) {
                    SwingUtilities.invokeLater(() -> output.append(t));
                }

                public void onEnd() {
                    SwingUtilities.invokeLater(() -> {
                        play.setEnabled(false);
                        next.setEnabled(false);
                        status.setText(status.getText() + "  [finished]");
                    });
                }
            });
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                play.setEnabled(false);
                next.setEnabled(false);
                status.setText("Error: " + e.getMessage());
                JOptionPane.showMessageDialog(top, e.toString(), "Visualizer error", JOptionPane.ERROR_MESSAGE);
            });
            throw e;
        }
    }

    private static void sleep(int ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
