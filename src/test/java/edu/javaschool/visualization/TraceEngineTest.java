package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TraceEngineTest {
    public static class ThreadedExample {
        private int count;

        void increment() {
            count++;
        }

        public static void main(String[] args) throws InterruptedException {
            ThreadedExample counter = new ThreadedExample();
            Thread first = new Thread(counter::increment, "first-worker");
            Thread second = new Thread(counter::increment, "second-worker");
            first.start();
            second.start();
            first.join();
            second.join();
            System.out.println("count=" + counter.count);
        }
    }

    @Test
    @Timeout(30)
    void tracesWorkerThreadsAndObjectFields() throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        StringBuffer output = new StringBuffer();
        new TraceEngine().run(ThreadedExample.class.getName(), System.getProperty("java.class.path"),
                new TraceEngine.Listener() {
                    public void onStep(TraceEngine.Step step) { steps.add(step); }
                    public void onOutput(String text) { output.append(text); }
                    public void onEnd() { }
                });

        assertTrue(steps.stream().anyMatch(s -> s.threadName().equals("first-worker")
                && s.method().equals("increment") && s.locals().containsKey("this.count")));
        assertTrue(steps.stream().anyMatch(s -> s.threadName().equals("second-worker")
                && s.method().equals("increment") && s.locals().containsKey("this.count")));
        assertTrue(output.toString().contains("count="), output.toString());
    }

    @Test
    @Timeout(30)
    void counterExampleStepsIntoBothWorkerThreads() throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        TraceEngine engine = new TraceEngine();
        engine.run(Counter.class.getName(), System.getProperty("java.class.path"),
                new TraceEngine.Listener() {
                    public void onStep(TraceEngine.Step step) {
                        steps.add(step);
                        long workers = steps.stream().filter(s -> s.method().equals("increment"))
                                .map(TraceEngine.Step::threadName).distinct().count();
                        if (workers == 2) engine.stop();
                    }
                    public void onOutput(String text) { }
                    public void onEnd() { }
                });

        assertEquals(2, steps.stream().filter(s -> s.method().equals("increment"))
                .map(TraceEngine.Step::threadName).distinct().count());
        assertTrue(steps.stream().anyMatch(s -> s.locals().containsKey("this.count")));
    }

    @Test
    @Timeout(30)
    void reportsMissingMainMethod() {
        var error = assertThrows(IllegalArgumentException.class, () -> new TraceEngine().run(
                PlaygroundTest.class.getName(), System.getProperty("java.class.path"), new TraceEngine.Listener() {
                    public void onStep(TraceEngine.Step step) { }
                    public void onOutput(String text) { }
                    public void onEnd() { }
                }));
        assertTrue(error.getMessage().contains("public static void main"), error.getMessage());
    }
}
