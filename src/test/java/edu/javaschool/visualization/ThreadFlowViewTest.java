package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ThreadFlowViewTest {
    @Test
    void showsObservedMainWorkerAndMainStepsWithoutInventingHandoffs() {
        List<TraceEngine.Step> steps = List.of(step(1, 10, "main", 1), step(2, 20, "worker", 2),
                step(3, 10, "main", 3));
        ThreadFlowView.Flow flow = ThreadFlowView.Flow.from(steps, 10, "main", "Example",
                List.of("start();", "doWork();", "finish();"), true);
        assertEquals(List.of("main", "worker"), flow.lanes().stream().map(ThreadFlowView.Lane::name).toList());
        assertEquals(List.of(0, 1, 0), flow.entries().stream().map(ThreadFlowView.Entry::lane).toList());
        assertEquals(List.of("start();", "doWork();", "finish();"),
                flow.entries().stream().map(ThreadFlowView.Entry::source).toList());
        assertTrue(flow.ended());
        assertFalse(flow.earlierDiscarded());

        ThreadFlowView.Flow replay = ThreadFlowView.Flow.from(steps.subList(0, 2), 10, "main", "Example",
                List.of("start();", "doWork();", "finish();"), false);
        assertEquals(2, replay.entries().size());
        assertFalse(replay.ended());
    }

    @Test
    void distinguishesThreadsWithTheSameNameAndKeepsMainAfterHistoryTruncation() {
        List<TraceEngine.Step> steps = List.of(step(20, 20, "worker", 1), step(21, 21, "worker", 1));
        ThreadFlowView.Flow flow = ThreadFlowView.Flow.from(steps, 10, "main", "Example", List.of("work();"), false);
        assertEquals(List.of("main", "worker (1)", "worker (2)"),
                flow.lanes().stream().map(ThreadFlowView.Lane::name).toList());
        assertEquals(List.of(1, 2), flow.entries().stream().map(ThreadFlowView.Entry::lane).toList());
        assertTrue(flow.lanes().getFirst().main());
        assertTrue(flow.earlierDiscarded());
    }

    @Test
    void animatesTheMarkerBetweenObservedSteps() throws Exception {
        AtomicReference<ThreadFlowView> view = new AtomicReference<>();
        AtomicReference<int[]> firstImage = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            ThreadFlowView flow = new ThreadFlowView();
            view.set(flow);
            List<TraceEngine.Step> steps = List.of(step(1, 10, "main", 1), step(2, 20, "worker", 2));
            flow.showSteps(steps.subList(0, 1), 10, "main", "Example", List.of("start();", "work();"), false, 600);
            flow.showSteps(steps, 10, "main", "Example", List.of("start();", "work();"), false, 600);
            firstImage.set(renderCanvas(flow));
        });
        try {
            Thread.sleep(500);
            AtomicReference<int[]> lastImage = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> lastImage.set(renderCanvas(view.get())));
            assertFalse(java.util.Arrays.equals(firstImage.get(), lastImage.get()));
        } finally {
            SwingUtilities.invokeAndWait(() -> view.get().stop());
        }
    }

    private TraceEngine.Step step(int number, long thread, String name, int line) {
        return new TraceEngine.Step(number, thread, name, "Example", "main", line, 1,
                Map.of(), Map.of(), List.of());
    }

    private int[] renderCanvas(ThreadFlowView view) {
        JScrollPane pane = (JScrollPane) view.getComponent(1);
        JComponent canvas = (JComponent) pane.getViewport().getView();
        Dimension size = canvas.getPreferredSize();
        canvas.setSize(size);
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            canvas.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image.getRGB(0, 0, size.width, size.height, null, 0, size.width);
    }
}
