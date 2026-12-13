package edu.javaschool.visualization;

import java.util.ArrayList;
import java.util.List;

/** Bounded snapshots; moving backward never changes the debuggee. */
final class TraceHistory {
    private final int limit;
    private final List<TraceEngine.Step> steps = new ArrayList<>();
    private int index = -1;

    TraceHistory(int limit) {
        if (limit < 1) throw new IllegalArgumentException("History limit must be positive");
        this.limit = limit;
    }

    void add(TraceEngine.Step step) {
        boolean following = steps.isEmpty() || atLatest();
        if (steps.size() == limit) {
            steps.remove(0);
            index = Math.max(0, index - 1);
        }
        steps.add(step);
        if (following) index = steps.size() - 1;
    }

    boolean canPrevious() { return index > 0; }
    boolean canNext() { return index >= 0 && index < steps.size() - 1; }
    boolean atLatest() { return index == steps.size() - 1; }
    boolean isEmpty() { return steps.isEmpty(); }
    TraceEngine.Step current() { return steps.get(index); }
    void previous() { if (canPrevious()) index--; }
    void next() { if (canNext()) index++; }
    void latest() { if (!steps.isEmpty()) index = steps.size() - 1; }

    /** Moves to the retained step with this number; returns false if it is no longer retained. */
    boolean select(int stepNumber) {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).number() == stepNumber) {
                index = i;
                return true;
            }
        }
        return false;
    }

    /** Selects the retained step whose number is closest to the requested one. */
    void selectNearest(int stepNumber) {
        int best = -1;
        for (int i = 0; i < steps.size(); i++) {
            if (best < 0 || Math.abs(steps.get(i).number() - stepNumber) < Math.abs(steps.get(best).number() - stepNumber)) {
                best = i;
            }
        }
        if (best >= 0) index = best;
    }

    int currentIndex() { return index; }

    List<TraceEngine.Step> all() {
        return List.copyOf(steps);
    }

    List<TraceEngine.Step> throughCurrent() {
        return List.copyOf(steps.subList(0, index + 1));
    }
}
