package edu.javaschool.visualization;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns recorded stops and runtime events into a readable story.
 * A stop happens BEFORE its line runs, so what a line did is only known from later records on the same thread.
 */
final class Story {
    enum Type { THREAD_START, STEP, THREAD_END, PROGRAM_END }

    /**
     * @param effects        facts recorded while the line ran (empty if none or not known yet)
     * @param effectsKnown   false while the line has not run yet
     * @param revealedAt     step number whose record revealed the effects (Integer.MAX_VALUE if at the end of the run)
     */
    record Item(Type type, int stepNumber, long threadId, String threadName, String className, String method,
                int line, String source, JavaLessons.Lesson lesson, List<RuntimeEvent> effects,
                boolean effectsKnown, int revealedAt, int dropped) {
        boolean isStep() { return type == Type.STEP; }
    }

    private final List<Item> items;
    private final List<TraceEngine.Step> steps;
    private final Map<Integer, TraceEngine.Step> nextOnThread;
    private final List<Long> threadOrder;

    private Story(List<Item> items, List<TraceEngine.Step> steps, Map<Integer, TraceEngine.Step> nextOnThread) {
        this.items = items;
        this.steps = steps;
        this.nextOnThread = nextOnThread;
        this.threadOrder = steps.stream().map(TraceEngine.Step::threadId).distinct().toList();
    }

    /** Position of a thread by first appearance, used for consistent colours. */
    int threadIndex(long threadId) {
        int index = threadOrder.indexOf(threadId);
        return Math.max(0, index);
    }

    static Story build(List<TraceEngine.Step> steps, List<RuntimeEvent> trailing, boolean finished,
                       String target, List<String> source) {
        Map<Integer, TraceEngine.Step> next = new HashMap<>();
        Map<Long, TraceEngine.Step> lastByThread = new HashMap<>();
        Map<Long, List<RuntimeEvent>> trailingByThread = new LinkedHashMap<>();
        for (RuntimeEvent event : trailing) {
            trailingByThread.computeIfAbsent(event.threadId(), id -> new ArrayList<>()).add(event);
        }
        List<Item> items = new ArrayList<>();
        for (TraceEngine.Step step : steps) {
            TraceEngine.Step before = lastByThread.put(step.threadId(), step);
            boolean starts = step.number() == 1
                    || step.events().stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.THREAD_STARTED);
            if (before == null && starts) {
                items.add(new Item(Type.THREAD_START, step.number(), step.threadId(), step.threadName(),
                        step.className(), step.method(), step.line(), "", null, step.events(), true,
                        step.number(), step.droppedEvents()));
            } else if (before != null) {
                next.put(before.number(), step);
            }
        }
        List<Item> ordered = new ArrayList<>();
        Map<Integer, Item> startMarkers = new HashMap<>();
        for (Item item : items) startMarkers.put(item.stepNumber(), item);
        for (TraceEngine.Step step : steps) {
            Item marker = startMarkers.get(step.number());
            if (marker != null) ordered.add(marker);
            String line = sourceLine(step, target, source);
            TraceEngine.Step following = next.get(step.number());
            List<RuntimeEvent> effects;
            boolean known;
            int revealed;
            int dropped = 0;
            if (following != null) {
                effects = following.events();
                known = true;
                revealed = following.number();
                dropped = following.droppedEvents();
            } else if (finished) {
                effects = trailingByThread.getOrDefault(step.threadId(), List.of()).stream()
                        .filter(e -> e.kind() != RuntimeEvent.Kind.THREAD_ENDED).toList();
                known = true;
                revealed = Integer.MAX_VALUE;
            } else {
                effects = List.of();
                known = false;
                revealed = Integer.MAX_VALUE;
            }
            ordered.add(new Item(Type.STEP, step.number(), step.threadId(), step.threadName(), step.className(),
                    step.method(), step.line(), line == null ? "" : line,
                    JavaLessons.match(line).orElse(null), effects, known, revealed, dropped));
        }
        if (finished && !steps.isEmpty()) {
            int last = steps.getLast().number();
            Map<Long, String> names = new LinkedHashMap<>();
            steps.forEach(step -> names.put(step.threadId(), step.threadName()));
            for (RuntimeEvent event : trailing) {
                if (event.kind() == RuntimeEvent.Kind.THREAD_ENDED && names.containsKey(event.threadId())) {
                    ordered.add(new Item(Type.THREAD_END, last, event.threadId(), event.threadName(), "", "", 0, "",
                            null, List.of(event), true, Integer.MAX_VALUE, 0));
                }
            }
            TraceEngine.Step end = steps.getLast();
            ordered.add(new Item(Type.PROGRAM_END, last, end.threadId(), end.threadName(), "", "", 0, "",
                    null, List.of(), true, Integer.MAX_VALUE, 0));
        }
        return new Story(List.copyOf(ordered), List.copyOf(steps), Map.copyOf(next));
    }

    static String sourceLine(TraceEngine.Step step, String target, List<String> source) {
        boolean sameSource = step.className().equals(target) || step.className().startsWith(target + "$");
        return sameSource && step.line() > 0 && step.line() <= source.size()
                ? source.get(step.line() - 1).strip() : null;
    }

    List<Item> items() { return items; }

    List<TraceEngine.Step> steps() { return steps; }

    TraceEngine.Step stepNumbered(int number) {
        for (TraceEngine.Step step : steps) if (step.number() == number) return step;
        return null;
    }

    /** The recorded stop after this one on the same thread, or null. */
    TraceEngine.Step following(int stepNumber) {
        return nextOnThread.get(stepNumber);
    }

    /** Index of the STEP item for a step number, or -1. */
    int indexOfStep(int stepNumber) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isStep() && items.get(i).stepNumber() == stepNumber) return i;
        }
        return -1;
    }

    /** Every recorded runtime event in the order it happened. */
    List<RuntimeEvent> allEvents() {
        List<RuntimeEvent> all = new ArrayList<>();
        for (Item item : items) all.addAll(item.effects());
        all.sort(java.util.Comparator.comparingLong(RuntimeEvent::seq));
        return List.copyOf(all);
    }

    /** Text the program printed, reconstructed from the print calls recorded up to the selected stop. */
    static String console(List<RuntimeEvent> events, int uptoStep) {
        StringBuilder text = new StringBuilder();
        for (RuntimeEvent event : events) {
            if (event.kind() != RuntimeEvent.Kind.PRINTED || event.afterStep() >= uptoStep) continue;
            boolean formatted = event.extra().equals("printf") || event.extra().equals("format");
            text.append(formatted ? "[formatted] " + event.detail() : event.detail());
            if (!event.extra().equals("print")) text.append('\n');
        }
        return text.toString();
    }

    static String describe(RuntimeEvent event) {
        String label = RuntimeEvent.label(event.className(), event.method());
        return switch (event.kind()) {
            case CALL -> "Called " + label.substring(0, label.length() - 1) + event.detail() + ")"
                    + (event.extra().isEmpty() ? "" : " - invoked by " + callerText(event.extra()));
            case RETURN -> event.detail().equals("void") ? label + " finished (returns nothing)"
                    : label + " returned " + event.detail();
            case EXCEPTION -> "Exception " + event.detail() + " thrown in " + label + " - " + event.extra();
            case PRINTED -> "Printed " + quote(event.detail()) + " (" + event.extra() + ")";
            case THREAD_STARTED -> "Thread " + event.threadName() + " started running";
            case THREAD_ENDED -> "Thread " + event.threadName() + " finished";
        };
    }

    static String icon(RuntimeEvent.Kind kind) {
        return switch (kind) {
            case CALL -> "CALL";
            case RETURN -> "RETURN";
            case EXCEPTION -> "EXCEPTION";
            case PRINTED -> "PRINT";
            case THREAD_STARTED -> "THREAD+";
            case THREAD_ENDED -> "THREAD-";
        };
    }

    private static String callerText(String caller) {
        int dot = caller.lastIndexOf('.');
        if (dot < 0) return caller;
        String type = caller.substring(0, dot);
        String method = caller.substring(dot + 1);
        return RuntimeEvent.isLibraryClass(type) ? "JDK code " + type + "." + method
                : RuntimeEvent.label(type, method);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\n", "\\n") + "\"";
    }
}
