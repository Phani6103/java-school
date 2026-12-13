package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeCaptureTest {
    public static class Fixture {
        static int square(int n) {
            return n * n;
        }

        public static void main(String[] args) throws Exception {
            int s = square(4);
            System.out.println("square=" + s);
            Thread worker = new Thread(() -> System.out.println("in worker"), "fixture-worker");
            worker.start();
            worker.join();
            try {
                Integer.parseInt("x");
            } catch (NumberFormatException e) {
                System.out.println("caught");
            }
            try {
                throw new IllegalStateException("boom");
            } catch (IllegalStateException e) {
                System.out.println("handled");
            }
        }
    }

    private record Run(List<TraceEngine.Step> steps, List<RuntimeEvent> events) { }

    private Run run(Class<?> type) throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        List<RuntimeEvent> events = new ArrayList<>();
        new TraceEngine().run(type.getName(), System.getProperty("java.class.path"), new TraceEngine.Listener() {
            public void onStep(TraceEngine.Step step) {
                steps.add(step);
                events.addAll(step.events());
            }
            public void onOutput(String text) { }
            public void onEnd() { }
            public void onTrailingEvents(List<RuntimeEvent> trailing) { events.addAll(trailing); }
            public boolean wantsSnapshots() { return true; }
        });
        return new Run(steps, events);
    }

    @Test
    @Timeout(60)
    void recordsCallsReturnsPrintsThreadsAndExceptions() throws Exception {
        Run run = run(Fixture.class);
        List<RuntimeEvent> events = run.events();
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.CALL
                && e.method().equals("square") && e.detail().equals("n=4")
                && e.extra().endsWith("Fixture.main")), events.toString());
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.RETURN
                && e.method().equals("square") && e.detail().equals("16")));
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.PRINTED
                && e.detail().equals("square=16") && e.method().equals("main")), events.toString());
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.PRINTED
                && e.detail().equals("in worker") && e.threadName().equals("fixture-worker")));
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.THREAD_STARTED
                && e.threadName().equals("fixture-worker")));
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.THREAD_ENDED
                && e.threadName().equals("fixture-worker")));
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.EXCEPTION
                && e.detail().equals("java.lang.IllegalStateException: boom")
                && e.extra().contains("caught in")), events.toString());
        assertTrue(events.stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.EXCEPTION
                && e.detail().startsWith("java.lang.NumberFormatException")), events.toString());
        assertEquals(events.stream().map(RuntimeEvent::seq).sorted().toList(),
                events.stream().map(RuntimeEvent::seq).sorted().distinct().toList());
    }

    @Test
    @Timeout(60)
    void recordsTheCallStackIncludingLibraryFramesOnWorkerThreads() throws Exception {
        Run run = run(Fixture.class);
        TraceEngine.Step workerStep = run.steps().stream()
                .filter(s -> s.threadName().equals("fixture-worker")).findFirst().orElseThrow();
        assertTrue(workerStep.stack().stream().anyMatch(f -> f.className().equals("java.lang.Thread")
                && f.method().equals("run")), workerStep.stack().toString());
        assertTrue(workerStep.stack().getFirst().isUserCode());
        TraceEngine.Step main = run.steps().getFirst();
        assertEquals("main", main.stack().getFirst().method());
    }
}
