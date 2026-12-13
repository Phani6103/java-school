package edu.javaschool.visualization;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Whole-run picture data computed from a {@link Story}: lifelines, call tree, key moments, values over time. */
final class RunSummary {
    record Mark(int step, RuntimeEvent.Kind kind, String text) { }

    record Lifeline(long threadId, String name, int index, int firstStep, int lastStep, boolean ended,
                    List<Mark> marks) { }

    record Moment(int step, int threadIndex, RuntimeEvent.Kind kind, String text) { }

    static final class CallNode {
        final String label;
        final int depth;
        final int step;
        final boolean exception;
        String returned = "";
        final List<CallNode> children = new ArrayList<>();

        CallNode(String label, int depth, int step, boolean exception) {
            this.label = label;
            this.depth = depth;
            this.step = step;
            this.exception = exception;
        }

        String text() {
            return returned.isEmpty() ? label : label + "  ->  " + returned;
        }
    }

    record Series(String name, String threadName, int threadIndex, List<double[]> points) { }

    record Thrown(int step, String threadName, String type, String how) { }

    private final List<Lifeline> lifelines;
    private final List<Moment> moments;
    private final Map<Long, CallNode> callTrees;
    private final List<Thrown> exceptions;
    private final List<Moment> prints;
    private final List<Series> series;
    private final int firstStep;
    private final int lastStep;
    private final int calls;
    private final boolean finished;
    private final Story story;

    private RunSummary(Story story, List<Lifeline> lifelines, List<Moment> moments, Map<Long, CallNode> callTrees,
                       List<Thrown> exceptions, List<Moment> prints, List<Series> series, int calls, boolean finished) {
        this.story = story;
        this.lifelines = lifelines;
        this.moments = moments;
        this.callTrees = callTrees;
        this.exceptions = exceptions;
        this.prints = prints;
        this.series = series;
        this.calls = calls;
        this.finished = finished;
        this.firstStep = story.steps().isEmpty() ? 0 : story.steps().getFirst().number();
        this.lastStep = story.steps().isEmpty() ? 0 : story.steps().getLast().number();
    }

    List<Lifeline> lifelines() { return lifelines; }
    List<Moment> moments() { return moments; }
    Map<Long, CallNode> callTrees() { return callTrees; }
    List<Thrown> exceptions() { return exceptions; }
    List<Moment> prints() { return prints; }
    List<Series> series() { return series; }
    int firstStep() { return firstStep; }
    int lastStep() { return lastStep; }
    boolean finished() { return finished; }

    String glance() {
        long stepsCount = story.steps().size();
        return stepsCount + " steps on " + lifelines.size() + (lifelines.size() == 1 ? " thread" : " threads")
                + " | " + calls + " calls into your methods | " + exceptions.size()
                + (exceptions.size() == 1 ? " exception" : " exceptions") + " | " + prints.size() + " prints"
                + (finished ? "" : " | still running - this picture grows as you step");
    }

    static RunSummary from(Story story, boolean finished) {
        Map<Long, Lifeline> lines = new LinkedHashMap<>();
        Map<Long, List<Mark>> marks = new HashMap<>();
        Map<Long, Integer> lastStepOf = new HashMap<>();
        Map<Long, Integer> firstStepOf = new LinkedHashMap<>();
        for (TraceEngine.Step step : story.steps()) {
            firstStepOf.putIfAbsent(step.threadId(), step.number());
            lastStepOf.put(step.threadId(), step.number());
        }
        List<Moment> moments = new ArrayList<>();
        List<Moment> prints = new ArrayList<>();
        List<Thrown> thrown = new ArrayList<>();
        Map<Long, CallNode> trees = new LinkedHashMap<>();
        Map<Long, Deque<CallNode>> stacks = new HashMap<>();
        Map<Long, Boolean> ended = new HashMap<>();
        int calls = 0;
        for (Story.Item item : story.items()) {
            int idx = story.threadIndex(item.threadId());
            if (item.type() == Story.Type.THREAD_START) {
                moments.add(new Moment(item.stepNumber(), idx, RuntimeEvent.Kind.THREAD_STARTED,
                        item.stepNumber() == 1 ? "Program started on thread " + item.threadName()
                                : "Thread " + item.threadName() + " started"));
                TraceEngine.Step first = story.stepNumbered(item.stepNumber());
                CallNode root = trees.computeIfAbsent(item.threadId(),
                        id -> new CallNode("Thread " + item.threadName(), 0, item.stepNumber(), false));
                Deque<CallNode> stack = stacks.computeIfAbsent(item.threadId(), id -> new ArrayDeque<>());
                if (item.stepNumber() == 1 && first != null) {
                    List<RuntimeEvent.Frame> frames = first.stack();
                    if (!frames.isEmpty()) {
                        RuntimeEvent.Frame bottom = frames.getLast();
                        CallNode main = new CallNode(RuntimeEvent.label(bottom.className(), bottom.method()),
                                first.depth(), item.stepNumber(), false);
                        root.children.add(main);
                        stack.push(main);
                    }
                }
            }
            if (item.type() == Story.Type.THREAD_END) ended.put(item.threadId(), true);
            if (item.type() == Story.Type.PROGRAM_END) {
                moments.add(new Moment(item.stepNumber(), idx, null, "Program finished - every thread has ended"));
            }
            for (RuntimeEvent event : item.effects()) {
                int step = item.stepNumber();
                int ti = story.threadIndex(event.threadId());
                marks.computeIfAbsent(event.threadId(), id -> new ArrayList<>())
                        .add(new Mark(step, event.kind(), Story.describe(event)));
                CallNode root = trees.computeIfAbsent(event.threadId(),
                        id -> new CallNode("Thread " + event.threadName(), 0, step, false));
                Deque<CallNode> stack = stacks.computeIfAbsent(event.threadId(), id -> new ArrayDeque<>());
                switch (event.kind()) {
                    case CALL -> {
                        calls++;
                        while (!stack.isEmpty() && stack.peek().depth >= event.depth()) stack.pop();
                        String label = RuntimeEvent.label(event.className(), event.method());
                        label = label.substring(0, label.length() - 1) + event.detail() + ")";
                        CallNode node = new CallNode(label, event.depth(), step, false);
                        (stack.isEmpty() ? root : stack.peek()).children.add(node);
                        stack.push(node);
                        if (!event.extra().isEmpty() && RuntimeEvent.isLibraryClass(
                                event.extra().substring(0, Math.max(0, event.extra().lastIndexOf('.'))))) {
                            moments.add(new Moment(step, ti, event.kind(), Story.describe(event)
                                    .replace("Called ", event.threadName() + " ran ")));
                        }
                    }
                    case RETURN -> {
                        CallNode match = null;
                        for (CallNode node : stack) {
                            if (node.depth == event.depth() && node.label.startsWith(
                                    RuntimeEvent.label(event.className(), event.method()).replace("()", ""))) {
                                match = node;
                                break;
                            }
                        }
                        if (match != null) {
                            match.returned = event.detail().equals("void") ? "done" : event.detail();
                            while (!stack.isEmpty() && stack.peek() != match) stack.pop();
                            if (!stack.isEmpty()) stack.pop();
                        }
                    }
                    case EXCEPTION -> {
                        CallNode node = new CallNode("Exception " + event.detail() + " (" + event.extra() + ")",
                                event.depth(), step, true);
                        while (!stack.isEmpty() && stack.peek().depth > event.depth()) stack.pop();
                        (stack.isEmpty() ? root : stack.peek()).children.add(node);
                        thrown.add(new Thrown(step, event.threadName(), event.detail(),
                                "thrown in " + RuntimeEvent.label(event.className(), event.method()) + " - " + event.extra()));
                        moments.add(new Moment(step, ti, event.kind(), Story.describe(event)));
                    }
                    case PRINTED -> {
                        String text = "Printed \"" + event.detail().replace("\n", "\\n") + "\"";
                        Moment moment = new Moment(step, ti, event.kind(), event.threadName() + ": " + text);
                        prints.add(moment);
                        moments.add(moment);
                    }
                    case THREAD_ENDED -> moments.add(new Moment(step, ti, event.kind(),
                            "Thread " + event.threadName() + " finished"));
                    case THREAD_STARTED -> { }
                }
            }
        }
        for (Map.Entry<Long, Integer> first : firstStepOf.entrySet()) {
            long id = first.getKey();
            TraceEngine.Step any = story.steps().stream().filter(s -> s.threadId() == id).findFirst().orElseThrow();
            lines.put(id, new Lifeline(id, any.threadName(), story.threadIndex(id), first.getValue(),
                    lastStepOf.get(id), ended.getOrDefault(id, false), List.copyOf(marks.getOrDefault(id, List.of()))));
        }
        return new RunSummary(story, List.copyOf(lines.values()), List.copyOf(moments), trees,
                List.copyOf(thrown), List.copyOf(prints), series(story), calls, finished);
    }

    private static List<Series> series(Story story) {
        Map<String, List<double[]>> points = new LinkedHashMap<>();
        Map<String, TraceEngine.Step> owner = new HashMap<>();
        for (TraceEngine.Step step : story.steps()) {
            step.numbers().forEach((name, value) -> {
                String key = step.threadId() + "|" + name;
                List<double[]> list = points.computeIfAbsent(key, k -> new ArrayList<>());
                if (list.isEmpty() || list.getLast()[1] != value) list.add(new double[]{step.number(), value});
                owner.putIfAbsent(key, step);
            });
        }
        List<Series> result = new ArrayList<>();
        points.forEach((key, list) -> {
            if (list.size() < 2) return;
            TraceEngine.Step step = owner.get(key);
            result.add(new Series(key.substring(key.indexOf('|') + 1), step.threadName(),
                    story.threadIndex(step.threadId()), List.copyOf(list)));
        });
        result.sort((a, b) -> Integer.compare(b.points().size(), a.points().size()));
        return List.copyOf(result.subList(0, Math.min(6, result.size())));
    }
}
