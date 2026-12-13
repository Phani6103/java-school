package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class VisualizerWindowFlowTest {
    @Test
    @Timeout(60)
    void animationFollowsTheRunAndClickingAStepJumpsBackToIt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display");
        String target = RuntimeCaptureTest.Fixture.class.getName();
        TraceEngine engine = new TraceEngine();
        VisualizerWindow window = new VisualizerWindow(target,
                Path.of("src/test/java/edu/javaschool/visualization/RuntimeCaptureTest.java"), engine, 0);
        try {
            window.open(true);
            engine.run(target, System.getProperty("java.class.path"), window);
            SwingUtilities.invokeAndWait(() -> { });
            SwingUtilities.invokeAndWait(() -> {
                AnimationPage page = window.animation();
                assertTrue(page.story().items().stream().anyMatch(i -> i.type() == Story.Type.PROGRAM_END));
                assertTrue(page.console().getText().contains("square=16"), page.console().getText());
                assertTrue(page.story().items().stream().anyMatch(i -> i.type() == Story.Type.THREAD_END
                        && i.threadName().equals("fixture-worker")));

                StoryTimeline timeline = page.timeline();
                int row = page.story().indexOfStep(2);
                timeline.dispatchEvent(new MouseEvent(timeline, MouseEvent.MOUSE_PRESSED, 0, 0, 20,
                        row * StoryTimeline.ROW + 10, 1, false));
                assertTrue(page.detail().text().contains("Step 2 | main"), page.detail().text());
                assertTrue(page.console().getText().contains("square=16") == false,
                        "console must rewind to what had been printed by step 2: " + page.console().getText());
            });
        } finally {
            window.close();
        }
    }
}
