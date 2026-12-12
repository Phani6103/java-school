package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class VisualizerWindowTest {
    @Test
    void describesThreadAndLambdaUsingAReadableSourceLocation() {
        TraceEngine.Step step = new TraceEngine.Step(7, 2, "pool-1-thread-1",
                "example.ExecutorDemo", "lambda$compareSubmissionMethods$0", 30, 1,
                Map.of(), Map.of(), List.of());
        String text = VisualizerWindow.statusText(step, "PAUSED", "example.ExecutorDemo");
        assertTrue(text.contains("PAUSED | Step 7 | Thread: pool-1-thread-1"));
        assertTrue(text.contains("ExecutorDemo.lambda in compareSubmissionMethods (line 30)"));
        assertFalse(text.contains("source not shown"));
        assertTrue(VisualizerWindow.statusText(step, "PAUSED", "example.Other").contains("source not shown"));
        assertTrue(VisualizerWindow.statusText(step, "FINISHED", "example.ExecutorDemo")
                .contains("Last recorded: "));
    }
}
