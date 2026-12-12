package edu.javaschool.visualization;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Line-by-line live visualizer.
 * Usage: LiveTracer [--console] [--delay=ms] fully.qualified.MainClass
 * Window: source with the current line highlighted, local variables, program output,
 * and a live JFreeChart of every numeric variable over execution steps.
 */
public class LiveTracer {

    public static void main(String[] args) throws Exception {
        boolean console = GraphicsEnvironment.isHeadless();
        int delay = 400;
        String target = null;
        for (String a : args) {
            if (a.equals("--console")) console = true;
            else if (a.startsWith("--delay=")) delay = Integer.parseInt(a.substring(8));
            else target = a;
        }
        if (target == null) {
            System.err.println("Usage: LiveTracer [--console] [--delay=ms] <fully.qualified.MainClass>");
            System.exit(1);
        }
        String classpath = System.getProperty("java.class.path");
        if (console) runConsole(target, classpath, delay);
        else runWindow(target, classpath, delay);
    }

    private static void runConsole(String target, String classpath, int delay) throws Exception {
        new TraceEngine().run(target, classpath, new TraceEngine.Listener() {
            public void onStep(TraceEngine.Step s) {
                System.out.printf("#%-3d %s.%s:%d %s%n", s.number(), s.className(), s.method(), s.line(), s.locals());
                sleep(delay);
            }
            public void onOutput(String t) {
                for (String l : t.split("\n")) System.out.println("      | " + l);
            }
            public void onEnd() { System.out.println("--- program finished ---"); }
        });
    }

    private static void runWindow(String target, String classpath, int initialDelay) throws Exception {
        String sourceFile = "src/main/java/" + target.replace('.', '/') + ".java";
        List<String> lines = Files.exists(Path.of(sourceFile)) ? Files.readAllLines(Path.of(sourceFile)) : List.of();

        JTextArea source = new JTextArea(String.join("\n", lines));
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

        JPanel top = new JPanel(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT));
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
            f.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
            f.setContentPane(top);
            f.setSize(1300, 800);
            f.setVisible(true);
            main.setDividerLocation(600);
            right.setDividerLocation(200);
        });

        engine.run(target, classpath, new TraceEngine.Listener() {
            Object tag;
            public void onStep(TraceEngine.Step s) {
                SwingUtilities.invokeLater(() -> {
                    status.setText("step " + s.number() + "  " + s.method() + "() line " + s.line());
                    vars.setRowCount(0);
                    s.locals().forEach((k, v) -> vars.addRow(new Object[]{k, v}));
                    s.numbers().forEach((k, v) -> {
                        XYSeries xs = series.computeIfAbsent(k, n -> {
                            XYSeries created = new XYSeries(n);
                            dataset.addSeries(created);
                            return created;
                        });
                        xs.add(s.number(), v);
                    });
                    try {
                        var h = source.getHighlighter();
                        if (tag != null) h.removeHighlight(tag);
                        int l = s.line() - 1;
                        if (l >= 0 && l < lines.size()) {
                            tag = h.addHighlight(source.getLineStartOffset(l), source.getLineEndOffset(l),
                                    new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(Color.YELLOW));
                            source.setCaretPosition(source.getLineStartOffset(l));
                        }
                    } catch (Exception ignored) { }
                });
                sleep(speed.getValue());
            }
            public void onOutput(String t) {
                SwingUtilities.invokeLater(() -> output.append(t));
            }
            public void onEnd() {
                SwingUtilities.invokeLater(() -> status.setText(status.getText() + "  [finished]"));
            }
        });
    }

    private static void sleep(int ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
