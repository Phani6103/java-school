package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.swing.*;
import javax.swing.tree.TreeNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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

    public static class CyclicArrayExample {
        public static void main(String[] args) {
            Object[] array = new Object[1];
            array[0] = array;
            System.out.println(array.length);
        }
    }

    public static class LibraryListExample {
        public static void main(String[] args) {
            java.util.LinkedList<Integer> list = new java.util.LinkedList<>();
            list.add(42);
            list.add(7);
            java.util.ArrayList<Integer> arrayList = new java.util.ArrayList<>();
            arrayList.add(99);
            System.out.println(list + " " + arrayList);
        }
    }

    public static class SnapshotBudgetExample {
        public static void main(String[] args) {
            Object[] nested = new Object[20];
            for (int i = 0; i < nested.length; i++) nested[i] = new int[20];
            int answer = 42;
            System.out.println(answer);
        }
    }

    public static class MapExample {
        public static void main(String[] args) {
            java.util.Map<String, Integer> scores = new java.util.HashMap<>();
            scores.put("Ada", 7);
            scores.put("Lin", 9);
            System.out.println(scores);
        }
    }

    public static class SameNameThreadsExample {
        static void work() {
            System.out.println("working");
        }

        public static void main(String[] args) throws InterruptedException {
            Thread first = new Thread(SameNameThreadsExample::work, "worker");
            Thread second = new Thread(SameNameThreadsExample::work, "worker");
            first.start();
            second.start();
            first.join();
            second.join();
        }
    }

    @Test
    @Timeout(30)
    void explainsSimplePrintAndAttributesItsOutputToTheLine() throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        List<RuntimeEvent> trailing = new ArrayList<>();
        StringBuffer output = new StringBuffer();
        new TraceEngine().run(SimpleCheck1.class.getName(), System.getProperty("java.class.path"),
                new TraceEngine.Listener() {
                    public void onStep(TraceEngine.Step step) { steps.add(step); }
                    public void onOutput(String text) { output.append(text); }
                    public void onTrailingEvents(List<RuntimeEvent> events) { trailing.addAll(events); }
                    public void onEnd() { }
                });
        List<String> source = Files.readAllLines(Path.of(
                "src/main/java/edu/javaschool/visualization/SimpleCheck1.java"));
        assertTrue(output.toString().contains("SimpleCheck1 running"));
        Story story = Story.build(steps, trailing, true, SimpleCheck1.class.getName(), source);
        Story.Item line = story.items().stream().filter(Story.Item::isStep).findFirst().orElseThrow();
        assertEquals("print", line.lesson().id());
        assertTrue(line.effects().stream().anyMatch(e -> e.kind() == RuntimeEvent.Kind.PRINTED
                && e.detail().equals("SimpleCheck1 running")), line.effects().toString());
        assertEquals("SimpleCheck1 running\n", Story.console(story.allEvents(), Integer.MAX_VALUE));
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

    @Test
    @Timeout(30)
    void capturesDetachedListsTreesAndArrays() throws Exception {
        List<TraceEngine.Step> listSteps = capture(LinkedListPlayground.class);
        List<TraceEngine.Step> treeSteps = capture(BinaryTreePlayground.class);
        List<TraceEngine.Step> arraySteps = capture(BubbleSortDemo.class);
        assertTrue(listSteps.stream().anyMatch(s -> contains(s.values(), "next", "val")));
        assertTrue(treeSteps.stream().anyMatch(s -> contains(s.values(), "left", "right")));
        assertTrue(arraySteps.stream().anyMatch(s -> containsArray(s.values())));
        assertTrue(listSteps.stream().anyMatch(s -> hasValue(s.values(), "val", "3")));
        assertTrue(treeSteps.stream().anyMatch(s -> hasValue(s.values(), "val", "8")));
        TraceEngine.Step list = listSteps.stream().filter(s -> hasValue(s.values(), "val", "3")
                && hasValue(s.values(), "val", "7") && hasValue(s.values(), "val", "5")).findFirst().orElseThrow();
        TraceEngine.Step tree = treeSteps.stream().filter(s -> hasValue(s.values(), "val", "8")
                && hasValue(s.values(), "val", "6")).findFirst().orElseThrow();
        TraceEngine.Step array = arraySteps.stream().filter(s -> containsArray(s.values())).findFirst().orElseThrow();
        DiagramModel listDiagram = DiagramModel.from(list.values(), DiagramModel.Kind.LIST);
        assertTrue(AnimationDiagram.Graph.from(list.values()).objects().values().stream()
                .anyMatch(node -> node.children().stream().anyMatch(field ->
                        field.name().equals("val") && field.value().equals("3"))));
        assertTrue(listDiagram.nodes.values().stream().anyMatch(node -> node.value().equals("3")
                && node.links().stream().anyMatch(link -> listDiagram.nodes.containsKey(link.target()))));
        DiagramModel treeDiagram = DiagramModel.from(tree.values(), DiagramModel.Kind.TREE);
        assertTrue(AnimationDiagram.Graph.from(tree.values()).objects().values().stream()
                .anyMatch(node -> node.children().stream().anyMatch(field ->
                        field.name().equals("val") && field.value().equals("8"))));
        assertTrue(treeDiagram.nodes.values().stream().anyMatch(node -> node.value().equals("8")
                && node.links().stream().anyMatch(link -> treeDiagram.nodes.containsKey(link.target()))));
        assertTrue(DiagramModel.from(array.values(), DiagramModel.Kind.ARRAY).arrays.stream()
                .anyMatch(row -> row.values().contains("5")));
        assertTrue(AnimationDiagram.Graph.from(array.values()).objects().values().stream()
                .anyMatch(node -> node.value().contains("[]@") && node.children().stream()
                        .anyMatch(field -> field.name().equals("[0]") && field.value().equals("5"))));
        SwingUtilities.invokeAndWait(() -> {
            StructureViews views = new StructureViews();
            JTabbedPane tabs = new JTabbedPane();
            views.addTabs(tabs);
            views.show(list.values(), list.threadName());
            assertTrue(tabText(tabs, "List").contains("[value = 3]"));
            assertTrue(tabText(tabs, "List").contains("[value = 7]"));
            views.show(tree.values(), tree.threadName());
            assertTrue(tabText(tabs, "Tree").contains("[value = 8]"));
            assertTrue(tabText(tabs, "Tree").contains("[value = 6]"));
            views.show(array.values(), array.threadName());
            assertTrue(tabText(tabs, "Arrays").contains("[0] = 5"));
        });
    }

    @Test
    @Timeout(30)
    void safelyCapturesCyclicArrays() throws Exception {
        List<TraceEngine.Step> steps = capture(CyclicArrayExample.class);
        assertTrue(steps.stream().anyMatch(s -> s.locals().values().stream()
                .anyMatch(value -> value.contains("[cycle]"))));
        assertTrue(steps.stream().anyMatch(s -> containsCycle(s.values())));
    }

    @Test
    @Timeout(30)
    void showsValuesFromStandardLinkedList() throws Exception {
        List<TraceEngine.Step> steps = capture(LibraryListExample.class);
        TraceEngine.Step step = steps.stream().filter(s -> hasValue(s.values(), "item", "42")
                && hasValue(s.values(), "item", "7") && hasValue(s.values(), "[0]", "99"))
                .findFirst().orElseThrow();
        DiagramModel diagram = DiagramModel.from(step.values(), DiagramModel.Kind.LIST);
        assertTrue(diagram.nodes.values().stream().anyMatch(node -> node.value().equals("42")
                && node.links().stream().anyMatch(link -> {
                    DiagramModel.Node next = diagram.nodes.get(link.target());
                    return next != null && next.value().equals("7");
                })));
        assertTrue(diagram.arrays.stream().anyMatch(row -> row.values().equals(List.of("99"))));
        SwingUtilities.invokeAndWait(() -> {
            StructureViews views = new StructureViews();
            JTabbedPane tabs = new JTabbedPane();
            views.addTabs(tabs);
            views.show(step.values(), step.threadName());
            assertTrue(tabText(tabs, "List").contains("[value = 42]"));
            assertTrue(tabText(tabs, "List").contains("[value = 7]"));
            assertTrue(tabText(tabs, "List").contains("[0] = 99"));
        });
    }

    @Test
    @Timeout(30)
    void showsLibraryExecutorFieldsInTheCommonAnimation() throws Exception {
        List<TraceEngine.Step> steps = capture(ExecutorServiceDemo.class);
        TraceEngine.Step step = steps.stream().filter(s -> s.values().stream()
                .anyMatch(value -> value.value().startsWith("java.util.concurrent.ThreadPoolExecutor@")
                        && value.children().stream().anyMatch(field ->
                        field.name().equals("corePoolSize") && field.value().equals("2"))))
                .findFirst().orElseThrow();
        AnimationDiagram.Graph graph = AnimationDiagram.Graph.from(step.values());
        assertTrue(graph.objects().values().stream().anyMatch(value ->
                value.value().startsWith("java.util.concurrent.ThreadPoolExecutor@")
                        && value.children().stream().anyMatch(field ->
                        field.name().equals("corePoolSize") && field.value().equals("2"))));
        assertTrue(steps.stream().anyMatch(s -> s.threadName().startsWith("pool-")));
        TraceEngine.Step first = steps.getFirst();
        List<String> source = Files.readAllLines(Path.of(
                "src/main/java/edu/javaschool/visualization/ExecutorServiceDemo.java"));
        ThreadFlowView.Flow flow = ThreadFlowView.Flow.from(steps, first.threadId(), first.threadName(),
                ExecutorServiceDemo.class.getName(), source, true);
        assertTrue(flow.lanes().getFirst().main());
        int workerIndex = -1;
        for (int i = 0; i < flow.entries().size(); i++) {
            if (flow.entries().get(i).step().threadName().startsWith("pool-")) {
                workerIndex = i;
                break;
            }
        }
        assertTrue(workerIndex > 0);
        assertNotEquals(0, flow.entries().get(workerIndex).lane());
        assertTrue(flow.entries().subList(workerIndex + 1, flow.entries().size()).stream()
                .anyMatch(entry -> entry.lane() == 0));
        assertTrue(flow.entries().get(workerIndex).source().contains("running on"));
        assertTrue(flow.ended());
        assertTrue(steps.stream().allMatch(s -> s.line() > 0), "Generated frames without source lines should be skipped");
        TraceEngine.Step futures = steps.stream().filter(s -> s.values().stream()
                .anyMatch(value -> value.name().equals("compareSubmissionMethods: supplyAsyncTask")))
                .findFirst().orElseThrow();
        List<Long> objectOrder = new ArrayList<>(AnimationDiagram.Graph.from(futures.values()).objects().keySet());
        List<Long> rootIds = futures.values().stream().map(ValueSnapshot::objectId)
                .filter(objectOrder::contains).distinct().toList();
        assertTrue(rootIds.size() >= 3);
        assertEquals(rootIds, objectOrder.subList(0, rootIds.size()));
        assertTrue(steps.stream().anyMatch(s -> {
            var objects = AnimationDiagram.Graph.from(s.values()).objects().values();
            return objects.stream().anyMatch(value -> value.value().startsWith("java.util.concurrent.FutureTask@")
                    && value.children().stream().anyMatch(field ->
                    field.name().equals("outcome") && field.value().equals("\"Result from submit\"")))
                    && objects.stream().anyMatch(value ->
                    value.value().startsWith("java.util.concurrent.CompletableFuture@")
                            && value.children().stream().anyMatch(field ->
                            field.name().equals("result") && field.value().equals("\"RESULT FROM SUPPLYASYNC\"")));
        }));
    }

    @Test
    @Timeout(30)
    void stepsThenAutomaticallyPlaysExecutorExample() throws Exception {
        TraceEngine engine = new TraceEngine();
        PlaybackControl playback = new PlaybackControl(0);
        var steps = new LinkedBlockingQueue<TraceEngine.Step>();
        StringBuffer output = new StringBuffer();
        var runner = Executors.newSingleThreadExecutor();
        try {
            var finished = runner.submit(() -> {
                engine.run(ExecutorServiceDemo.class.getName(), System.getProperty("java.class.path"),
                        new TraceEngine.Listener() {
                            public boolean wantsSnapshots() { return true; }
                            public void onStep(TraceEngine.Step step) {
                                steps.add(step);
                                try {
                                    if (!playback.awaitAdvance()) engine.stop();
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new IllegalStateException("Playback interrupted", e);
                                }
                            }
                            public void onOutput(String text) { output.append(text); }
                            public void onEnd() { }
                        });
                return null;
            });
            assertNotNull(steps.poll(10, TimeUnit.SECONDS));
            assertNull(steps.poll(200, TimeUnit.MILLISECONDS), "Playback must start paused");
            playback.next();
            assertNotNull(steps.poll(10, TimeUnit.SECONDS));
            playback.play();
            finished.get(20, TimeUnit.SECONDS);
            assertTrue(steps.stream().anyMatch(step -> step.threadName().startsWith("pool-")));
            assertTrue(output.toString().contains("RESULT FROM SUPPLYASYNC"));
        } finally {
            playback.close();
            engine.stop();
            runner.shutdownNow();
        }
    }

    @Test
    @Timeout(30)
    void identifiesDifferentThreadsEvenWhenTheirNamesMatch() throws Exception {
        List<TraceEngine.Step> steps = capture(SameNameThreadsExample.class);
        assertEquals(2, steps.stream().filter(step -> step.threadName().equals("worker"))
                .map(TraceEngine.Step::threadId).distinct().count());
    }

    @Test
    @Timeout(30)
    void comparesActualFutureOutcomesAsTheExampleRuns() throws Exception {
        List<FutureLesson.Comparison> comparisons = capture(ExecutorServiceDemo.class).stream()
                .flatMap(step -> FutureLesson.from(ExecutorServiceDemo.class.getName(), step.values()).stream())
                .toList();
        assertTrue(comparisons.stream().anyMatch(value -> value.input().state() == FutureLesson.State.FAILED
                && value.exceptionally().state() == FutureLesson.State.NOT_VISIBLE));
        assertTrue(comparisons.stream().anyMatch(value ->
                value.exceptionally().equals(new FutureLesson.Outcome(FutureLesson.State.SUCCEEDED, "\"Fallback value\""))
                && value.handle().state() == FutureLesson.State.NOT_VISIBLE));
        assertTrue(comparisons.stream().anyMatch(value ->
                value.handle().equals(new FutureLesson.Outcome(FutureLesson.State.SUCCEEDED, "\"Handled failure\""))
                && value.whenComplete().state() == FutureLesson.State.NOT_VISIBLE));
        assertTrue(comparisons.stream().anyMatch(value ->
                value.input().state() == FutureLesson.State.FAILED
                && value.exceptionally().state() == FutureLesson.State.SUCCEEDED
                && value.handle().state() == FutureLesson.State.SUCCEEDED
                && value.whenComplete().state() == FutureLesson.State.FAILED));
    }

    @Test
    @Timeout(30)
    void capturesOtherLocalsBeforeADeepObjectUsesTheSnapshotBudget() throws Exception {
        TraceEngine.Step step = capture(SnapshotBudgetExample.class).stream()
                .filter(s -> s.values().stream().anyMatch(value ->
                        value.name().equals("main: answer") && value.value().equals("42")))
                .findFirst().orElseThrow();
        assertTrue(hasValue(step.values(), "...", "20 more elements not captured"));
        assertTrue(AnimationDiagram.Graph.from(step.values()).roots().stream()
                .anyMatch(value -> value.name().equals("main: answer") && value.value().equals("42")));
    }

    @Test
    @Timeout(30)
    void showsMapEntriesWithoutStructureSpecificRules() throws Exception {
        TraceEngine.Step step = capture(MapExample.class).stream()
                .filter(s -> hasValue(s.values(), "key", "\"Ada\"") && hasValue(s.values(), "value", "7"))
                .findFirst().orElseThrow();
        AnimationDiagram.Graph graph = AnimationDiagram.Graph.from(step.values());
        assertTrue(graph.objects().values().stream().anyMatch(value ->
                value.value().startsWith("java.util.HashMap$Node@")
                        && value.children().stream().anyMatch(field ->
                        field.name().equals("key") && field.value().equals("\"Ada\""))
                        && value.children().stream().anyMatch(field ->
                        field.name().equals("value") && field.value().equals("7"))));
    }

    private List<TraceEngine.Step> capture(Class<?> target) throws Exception {
        List<TraceEngine.Step> steps = new ArrayList<>();
        new TraceEngine().run(target.getName(), System.getProperty("java.class.path"), new TraceEngine.Listener() {
            public boolean wantsSnapshots() { return true; }
            public void onStep(TraceEngine.Step step) { steps.add(step); }
            public void onOutput(String text) { }
            public void onEnd() { }
        });
        return steps;
    }

    private boolean contains(List<ValueSnapshot> values, String first, String second) {
        return values.stream().anyMatch(value ->
                (value.children().stream().anyMatch(child -> child.name().equals(first))
                        && value.children().stream().anyMatch(child -> child.name().equals(second)))
                        || contains(value.children(), first, second));
    }

    private boolean containsArray(List<ValueSnapshot> values) {
        return values.stream().anyMatch(value -> value.value().contains("[]@")
                && value.children().stream().anyMatch(child -> child.name().equals("[0]"))
                || containsArray(value.children()));
    }

    private boolean hasValue(List<ValueSnapshot> values, String name, String expected) {
        return values.stream().anyMatch(value -> value.name().equals(name) && value.value().equals(expected)
                || hasValue(value.children(), name, expected));
    }

    private boolean containsCycle(List<ValueSnapshot> values) {
        return values.stream().anyMatch(value -> value.value().contains("(cycle)") || containsCycle(value.children()));
    }

    private String tabText(JTabbedPane tabs, String name) {
        JTabbedPane structure = (JTabbedPane) tabs.getComponentAt(tabs.indexOfTab(name));
        JScrollPane pane = (JScrollPane) structure.getComponentAt(1);
        JTree tree = (JTree) pane.getViewport().getView();
        return treeText((TreeNode) tree.getModel().getRoot());
    }

    private String treeText(TreeNode node) {
        StringBuilder text = new StringBuilder(node.toString());
        for (int i = 0; i < node.getChildCount(); i++) {
            text.append('\n').append(treeText(node.getChildAt(i)));
        }
        return text.toString();
    }
}
