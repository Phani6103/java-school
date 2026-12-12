package edu.javaschool.visualization;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import javax.swing.JOptionPane;

/** Entry point for the line-by-line visualizer. */
public class LiveTracer {
    public static void main(String[] args) throws Exception {
        boolean console = GraphicsEnvironment.isHeadless();
        boolean autoPlay = false;
        int delay = 400;
        String target = null;
        Path selectedSource = null;
        for (String arg : args) {
            if (arg.equals("--console")) console = true;
            else if (arg.equals("--play")) autoPlay = true;
            else if (arg.startsWith("--delay=")) delay = Integer.parseInt(arg.substring(8));
            else if (arg.startsWith("--source=")) selectedSource = Path.of(arg.substring(9));
            else target = arg;
        }
        if ((target == null) == (selectedSource == null)) {
            throw new IllegalArgumentException("Specify one class name or --source=<Java file>, not both.");
        }
        String classpath = System.getProperty("java.class.path");
        if (selectedSource != null) {
            SourceProgram compiled;
            try {
                compiled = SourceProgram.compile(selectedSource, Path.of(""), classpath);
            } catch (IllegalArgumentException e) {
                if (!console) JOptionPane.showMessageDialog(null, e.getMessage(),
                        "Could not start visualizer", JOptionPane.ERROR_MESSAGE);
                throw e;
            }
            try (SourceProgram program = compiled) {
                run(program.mainClass(), program.classpath(classpath), selectedSource, delay, console, autoPlay);
            }
        } else {
            Path source = Path.of("src/main/java", target.replace('.', '/') + ".java");
            run(target, classpath, source, delay, console, autoPlay);
        }
    }

    private static void run(String target, String classpath, Path source, int delay, boolean console,
                            boolean autoPlay) throws Exception {
        TraceEngine engine = new TraceEngine();
        if (console) {
            engine.run(target, classpath, new TraceEngine.Listener() {
                public void onStep(TraceEngine.Step step) {
                    System.out.printf("#%-3d [%s] %s.%s:%d %s%n", step.number(), step.threadName(),
                            step.className(), step.method(), step.line(), step.locals());
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Playback interrupted", e);
                    }
                }
                public void onOutput(String text) {
                    for (String line : text.split("\n")) System.out.println("      | " + line);
                }
                public void onEnd() { System.out.println("--- program finished ---"); }
            });
        } else {
            VisualizerWindow window = new VisualizerWindow(target, source, engine, delay);
            window.open(autoPlay);
            try {
                engine.run(target, classpath, window);
            } catch (Exception e) {
                window.showError(e);
                throw e;
            }
        }
    }
}
