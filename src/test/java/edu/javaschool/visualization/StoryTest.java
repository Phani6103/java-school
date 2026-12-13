package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StoryTest {
    private static RuntimeEvent event(long seq, int after, RuntimeEvent.Kind kind, long thread, String name,
                                      String method, String detail, String extra) {
        return new RuntimeEvent(seq, after, kind, thread, name, "Example", method, 1, 2, detail, extra);
    }

    private static TraceEngine.Step step(int number, long thread, String name, int line, RuntimeEvent... events) {
        return new TraceEngine.Step(number, thread, name, "Example", "main", line, 1, Map.of(), Map.of(),
                List.of(), List.of(), List.of(events), 0);
    }

    private static final List<String> SOURCE = List.of("start();", "System.out.println(\"hi\");", "finish();");

    @Test
    void effectsOfALineComeFromTheNextStopOnTheSameThread() {
        var printed = event(1, 1, RuntimeEvent.Kind.PRINTED, 1, "main", "main", "hi", "println");
        List<TraceEngine.Step> steps = List.of(step(1, 1, "main", 1), step(2, 1, "main", 2, printed),
                step(3, 1, "main", 3));
        Story story = Story.build(steps, List.of(), false, "Example", SOURCE);
        assertEquals(List.of(Story.Type.THREAD_START, Story.Type.STEP, Story.Type.STEP, Story.Type.STEP),
                story.items().stream().map(Story.Item::type).toList());
        Story.Item second = story.items().get(2);
        assertEquals(2, second.stepNumber());
        assertEquals("print", second.lesson().id());
        assertFalse(second.effectsKnown() && !second.effects().isEmpty());
        Story.Item first = story.items().get(1);
        assertTrue(first.effectsKnown());
        assertEquals(2, first.revealedAt());
        assertFalse(story.items().get(3).effectsKnown());
        assertEquals(1, story.indexOfStep(1) );
    }

    @Test
    void shortProgramGetsItsEffectsAndEndMarkersFromTrailingEvents() {
        var printed = event(1, 1, RuntimeEvent.Kind.PRINTED, 1, "main", "main", "hi", "println");
        var ended = event(2, 1, RuntimeEvent.Kind.THREAD_ENDED, 1, "main", "", "Thread finished", "");
        List<TraceEngine.Step> steps = List.of(step(1, 1, "main", 2));
        Story running = Story.build(steps, List.of(), false, "Example", SOURCE);
        assertFalse(running.items().get(1).effectsKnown());
        Story done = Story.build(steps, List.of(printed, ended), true, "Example", SOURCE);
        Story.Item line = done.items().get(1);
        assertTrue(line.effectsKnown());
        assertEquals(List.of(printed), line.effects());
        assertEquals(Integer.MAX_VALUE, line.revealedAt());
        assertEquals(List.of(Story.Type.THREAD_START, Story.Type.STEP, Story.Type.THREAD_END, Story.Type.PROGRAM_END),
                done.items().stream().map(Story.Item::type).toList());
        assertEquals("hi\n", Story.console(done.allEvents(), Integer.MAX_VALUE));
        assertEquals("", Story.console(done.allEvents(), 1));
    }

    @Test
    void workerThreadsGetAStartMarkerWithTheEventsThatPrecededTheirFirstStop() {
        var started = event(1, 1, RuntimeEvent.Kind.THREAD_STARTED, 2, "worker", "", "Thread started", "");
        var call = event(2, 1, RuntimeEvent.Kind.CALL, 2, "worker", "lambda$main$0", "",
                "java.util.concurrent.FutureTask.run");
        List<TraceEngine.Step> steps = List.of(step(1, 1, "main", 1), step(2, 2, "worker", 2, started, call));
        Story story = Story.build(steps, List.of(), false, "Example", SOURCE);
        Story.Item marker = story.items().get(2);
        assertEquals(Story.Type.THREAD_START, marker.type());
        assertEquals("worker", marker.threadName());
        assertEquals(List.of(started, call), marker.effects());
        assertTrue(Story.describe(call).contains("invoked by JDK code java.util.concurrent.FutureTask.run"));
        assertFalse(story.items().get(1).effectsKnown());
    }

    @Test
    void doesNotInventAStartForAThreadWhoseEarlierHistoryWasDropped() {
        List<TraceEngine.Step> steps = List.of(step(500, 2, "worker", 2), step(501, 2, "worker", 3));
        Story story = Story.build(steps, List.of(), false, "Example", SOURCE);
        assertEquals(List.of(Story.Type.STEP, Story.Type.STEP), story.items().stream().map(Story.Item::type).toList());
        assertTrue(story.items().getFirst().effectsKnown());
    }

    @Test
    void describesEventsInPlainEnglish() {
        var thrown = event(1, 1, RuntimeEvent.Kind.EXCEPTION, 1, "main", "work",
                "java.lang.IllegalStateException: boom", "caught in Example.main (line 9)");
        var returned = event(2, 1, RuntimeEvent.Kind.RETURN, 1, "main", "square", "16", "");
        assertEquals("Exception java.lang.IllegalStateException: boom thrown in Example.work() - caught in Example.main (line 9)",
                Story.describe(thrown));
        assertEquals("Example.square() returned 16", Story.describe(returned));
    }
}
