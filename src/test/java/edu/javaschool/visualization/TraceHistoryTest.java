package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TraceHistoryTest {
    private TraceEngine.Step step(int number) {
        return new TraceEngine.Step(number, 1, "main", "Example", "main", number, 1, Map.of(), Map.of(), List.of());
    }

    @Test
    void replaysWithoutChangingLiveHistoryAndBoundsStorage() {
        TraceHistory history = new TraceHistory(3);
        history.add(step(1));
        history.add(step(2));
        history.add(step(3));
        history.previous();
        assertEquals(2, history.current().number());
        history.add(step(4));
        assertEquals(2, history.current().number());
        assertFalse(history.canPrevious());
        history.next();
        assertEquals(3, history.current().number());
        history.latest();
        assertEquals(4, history.current().number());
        assertTrue(history.atLatest());
        history.add(step(5));
        assertEquals(List.of(3, 4, 5),
                history.throughCurrent().stream().map(TraceEngine.Step::number).toList());
    }
}
