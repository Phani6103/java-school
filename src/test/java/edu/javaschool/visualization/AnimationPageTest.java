package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AnimationPageTest {
    private record Run(List<TraceEngine.Step> steps, List<RuntimeEvent> trailing, List<String> source) { }

    private static Run trace(Class<?> type, String sourceFile) throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        List<RuntimeEvent> trailing = new ArrayList<>();
        new TraceEngine().run(type.getName(), System.getProperty("java.class.path"), new TraceEngine.Listener() {
            public void onStep(TraceEngine.Step step) { steps.add(step); }
            public void onOutput(String text) { }
            public void onEnd() { }
            public void onTrailingEvents(List<RuntimeEvent> events) { trailing.addAll(events); }
            public boolean wantsSnapshots() { return true; }
        });
        return new Run(steps, trailing, Files.readAllLines(Path.of(sourceFile)));
    }

    private static final String FIXTURE_SOURCE = "src/test/java/edu/javaschool/visualization/RuntimeCaptureTest.java";

    private static AnimationPage page(Run run, int selected, boolean finished, String target) {
        AnimationPage page = new AnimationPage();
        TraceEngine.Step first = run.steps().getFirst();
        page.show(run.steps(), selected, run.trailing(), finished, first.threadId(), first.threadName(), target,
                run.source(), 0);
        return page;
    }

    private static void snapshot(JComponent component, String name) throws Exception {
        String directory = System.getProperty("visualizer.snapshots");
        component.setSize(1100, 720);
        layoutAll(component);
        if (directory == null) return;
        BufferedImage image = new BufferedImage(1100, 720, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        component.paint(g);
        g.dispose();
        ImageIO.write(image, "png", new File(directory, name + ".png"));
    }

    private static void layoutAll(Component component) {
        component.doLayout();
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) layoutAll(child);
        }
    }

    @Test
    @Timeout(60)
    void deepDiveSeparatesConceptFromObservedFactsForASimpleProgram() throws Exception {
        Run run = trace(SimpleCheck1.class, "src/main/java/edu/javaschool/visualization/SimpleCheck1.java");
        String target = SimpleCheck1.class.getName();
        SwingUtilities.invokeAndWait(() -> {
            try {
                Run justStarted = new Run(run.steps().subList(0, 1), List.of(), run.source());
                AnimationPage atStart = page(justStarted, 0, false, target);
                String live = atStart.detail().text();
                assertTrue(live.contains("JAVA CONCEPT"), live);
                assertTrue(live.contains("Printing to the console"));
                assertTrue(live.contains("has not run yet"), live);
                assertEquals("", atStart.console().getText());

                AnimationPage replayed = page(run, 0, true, target);
                assertTrue(replayed.detail().text().contains("SimpleCheck1 running"), replayed.detail().text());
                assertEquals("", replayed.console().getText());

                AnimationPage atEnd = page(run, run.steps().size() - 1, true, target);
                assertEquals("SimpleCheck1 running\n", atEnd.console().getText());
                snapshot(atEnd, "simple");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @Timeout(60)
    void clickingATimelineRowSelectsThatStepAndKeysMoveBetweenSteps() throws Exception {
        Run run = trace(RuntimeCaptureTest.Fixture.class, FIXTURE_SOURCE);
        String target = RuntimeCaptureTest.Fixture.class.getName();
        SwingUtilities.invokeAndWait(() -> {
            AnimationPage page = page(run, run.steps().size() - 1, true, target);
            AtomicInteger chosen = new AtomicInteger();
            page.setOnSelect(chosen::set);
            StoryTimeline timeline = page.timeline();
            int row = page.story().indexOfStep(run.steps().get(2).number());
            timeline.dispatchEvent(new MouseEvent(timeline, MouseEvent.MOUSE_PRESSED, 0, 0, 20,
                    row * StoryTimeline.ROW + 10, 1, false));
            assertEquals(run.steps().get(2).number(), chosen.get());
            page.show(run.steps(), 2, run.trailing(), true, 1, "main", target, run.source(), 0);
            timeline.moveSelection(1);
            assertEquals(run.steps().get(3).number(), chosen.get());
            timeline.moveSelection(-1);
            assertEquals(run.steps().get(1).number(), chosen.get());
        });
    }

    @Test
    @Timeout(60)
    void callStackAndStoryShowThreadsAndWhoRanTheTask() throws Exception {
        Run run = trace(RuntimeCaptureTest.Fixture.class, FIXTURE_SOURCE);
        String target = RuntimeCaptureTest.Fixture.class.getName();
        int worker = 0;
        for (int i = 0; i < run.steps().size(); i++) {
            if (run.steps().get(i).threadName().equals("fixture-worker")) {
                worker = i;
                break;
            }
        }
        int selected = worker;
        SwingUtilities.invokeAndWait(() -> {
            AnimationPage page = page(run, selected, true, target);
            assertEquals("main", page.story().items().getFirst().threadName());
            assertTrue(page.callStack().frames().stream().anyMatch(f -> f.method().equals("run")
                    && f.className().equals("java.lang.Thread")));
            assertTrue(page.detail().text().contains("Thread.run"));
            assertTrue(page.story().items().stream().anyMatch(i -> i.type() == Story.Type.THREAD_START
                    && i.threadName().equals("fixture-worker")));
            assertTrue(page.story().items().stream().anyMatch(i -> i.type() == Story.Type.PROGRAM_END));
            try {
                snapshot(page, "worker");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    @Timeout(60)
    void summaryPicturesThreadsCallsExceptionsOutputAndValues() throws Exception {
        Run run = trace(RuntimeCaptureTest.Fixture.class, FIXTURE_SOURCE);
        String target = RuntimeCaptureTest.Fixture.class.getName();
        Story story = Story.build(run.steps(), run.trailing(), true, target, run.source());
        RunSummary summary = RunSummary.from(story, true);
        assertTrue(summary.lifelines().stream().anyMatch(l -> l.name().equals("fixture-worker") && l.ended()));
        assertTrue(summary.lifelines().stream().anyMatch(l -> l.name().equals("main")
                && l.marks().stream().anyMatch(m -> m.kind() == RuntimeEvent.Kind.EXCEPTION)));
        assertTrue(summary.exceptions().stream().anyMatch(e -> e.type().contains("IllegalStateException: boom")
                && e.how().contains("caught in")));
        assertTrue(summary.prints().stream().anyMatch(p -> p.text().contains("square=16")));
        assertTrue(summary.moments().stream().anyMatch(m -> m.text().contains("Thread fixture-worker started")));
        StringBuilder tree = new StringBuilder();
        dump(summary.callTrees().values().iterator().next(), 0, tree);
        assertTrue(tree.toString().contains("Fixture.main()"), tree.toString());
        assertTrue(tree.toString().contains("Fixture.square(n=4)  ->  16"), tree.toString());
        assertTrue(summary.glance().contains("2 threads"));
        SwingUtilities.invokeAndWait(() -> {
            AnimationPage page = page(run, run.steps().size() - 1, true, target);
            page.showSummary();
            assertNotNull(page.summary().summary());
            try {
                snapshot(page, "summary");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void dump(RunSummary.CallNode node, int depth, StringBuilder out) {
        out.append("  ".repeat(depth)).append(node.text()).append('\n');
        node.children.forEach(child -> dump(child, depth + 1, out));
    }

    @Test
    @Timeout(120)
    void executorServiceDemoShowsPoolWorkersTasksAndExceptions() throws Exception {
        String type = ExecutorServiceDemo.class.getName();
        Run run = trace(ExecutorServiceDemo.class, "src/main/java/edu/javaschool/visualization/ExecutorServiceDemo.java");
        Story story = Story.build(run.steps(), run.trailing(), true, type, run.source());
        RunSummary summary = RunSummary.from(story, true);
        assertTrue(summary.lifelines().stream().anyMatch(l -> l.name().startsWith("pool-1-thread-")), summary.glance());
        assertTrue(summary.prints().stream().anyMatch(p -> p.text().contains("submit task running on pool-")));
        assertTrue(summary.exceptions().stream().anyMatch(e -> e.type().contains("CompletionException")
                || e.type().contains("IllegalArgumentException")), summary.exceptions().toString());
        int worker = -1;
        for (int i = 0; i < run.steps().size(); i++) {
            TraceEngine.Step step = run.steps().get(i);
            if (step.threadName().startsWith("pool-1-thread-")
                    && step.stack().stream().anyMatch(f -> f.method().equals("runWorker"))) {
                worker = i;
                break;
            }
        }
        assertTrue(worker >= 0);
        int selected = worker;
        SwingUtilities.invokeAndWait(() -> {
            AnimationPage page = page(run, selected, true, type);
            String text = page.detail().text();
            assertTrue(text.contains("ThreadPoolExecutor.runWorker"), text);
            assertTrue(text.contains("FutureTask.run") || text.contains("CompletableFuture"), text);
            try {
                snapshot(page, "executor-worker");
                page.show(run.steps(), run.steps().size() - 1, run.trailing(), true, 1, "main", type,
                        run.source(), 0);
                page.showSummary();
                snapshot(page, "executor-summary");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void callStackStageDescribesPushesAndPops() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            CallStackStage stage = new CallStackStage();
            RuntimeEvent.Frame main = new RuntimeEvent.Frame("Example", "main", 3);
            RuntimeEvent.Frame work = new RuntimeEvent.Frame("Example", "work", 9);
            try {
                stage.show("main", List.of(main), false);
                stage.show("main", List.of(work, main), true);
                assertEquals("pushed: Example.work()", stage.caption());
                stage.show("main", List.of(main), true);
                assertEquals("popped: Example.work()", stage.caption());
                stage.show("worker", List.of(main), true);
                assertEquals("", stage.caption());
            } finally {
                stage.stop();
            }
        });
    }
}
