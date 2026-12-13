package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FutureLessonTest {
    private static final String TARGET = "edu.javaschool.visualization.ExecutorServiceDemo";

    @Test
    void distinguishesPendingNullSuccessFailureAndUncapturedDetails() {
        assertEquals(FutureLesson.State.PENDING, state(future("failedTask", scalar("result", "null"))));
        ValueSnapshot nullResult = new ValueSnapshot("result",
                "java.util.concurrent.CompletableFuture$AltResult@2", 2, List.of(scalar("ex", "null")));
        assertEquals(new FutureLesson.Outcome(FutureLesson.State.SUCCEEDED, "null"),
                comparison(future("failedTask", nullResult)).input());
        ValueSnapshot error = new ValueSnapshot("ex", "java.lang.IllegalArgumentException@3", 3,
                List.of(scalar("detailMessage", "\"Invalid input\"")));
        ValueSnapshot failure = new ValueSnapshot("result",
                "java.util.concurrent.CompletableFuture$AltResult@2", 2, List.of(error));
        assertEquals(new FutureLesson.Outcome(FutureLesson.State.FAILED, "IllegalArgumentException: \"Invalid input\""),
                comparison(future("failedTask", failure)).input());
        ValueSnapshot incomplete = new ValueSnapshot("result",
                "java.util.concurrent.CompletableFuture$AltResult@2 (depth limit)", 2, List.of());
        assertEquals(FutureLesson.State.UNAVAILABLE, state(future("failedTask", incomplete)));
        assertEquals(FutureLesson.State.UNAVAILABLE, state(future("failedTask")));
        assertEquals(FutureLesson.State.NOT_VISIBLE, comparison(future("failedTask")).handle().state());
        assertTrue(FutureLesson.from("Other", List.of(future("failedTask"))).isEmpty());
    }

    private FutureLesson.State state(ValueSnapshot future) {
        return comparison(future).input().state();
    }

    private FutureLesson.Comparison comparison(ValueSnapshot future) {
        return FutureLesson.from(TARGET, List.of(future)).orElseThrow();
    }

    private ValueSnapshot future(String name, ValueSnapshot... fields) {
        return new ValueSnapshot("demonstrateCompletableFutureErrorHandling: " + name,
                "java.util.concurrent.CompletableFuture@1", 1, List.of(fields));
    }

    private ValueSnapshot scalar(String name, String value) {
        return new ValueSnapshot(name, value, 0, List.of());
    }
}
