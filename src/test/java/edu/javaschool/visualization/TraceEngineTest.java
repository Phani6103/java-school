package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.swing.*;
import javax.swing.tree.TreeNode;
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
        assertTrue(listDiagram.nodes.values().stream().anyMatch(node -> node.value().equals("3")
                && node.links().stream().anyMatch(link -> listDiagram.nodes.containsKey(link.target()))));
        DiagramModel treeDiagram = DiagramModel.from(tree.values(), DiagramModel.Kind.TREE);
        assertTrue(treeDiagram.nodes.values().stream().anyMatch(node -> node.value().equals("8")
                && node.links().stream().anyMatch(link -> treeDiagram.nodes.containsKey(link.target()))));
        assertTrue(DiagramModel.from(array.values(), DiagramModel.Kind.ARRAY).arrays.stream()
                .anyMatch(row -> row.values().contains("5")));
        SwingUtilities.invokeAndWait(() -> {
            StructureViews views = new StructureViews();
            JTabbedPane tabs = new JTabbedPane();
            views.addTabs(tabs);
            views.show(list.values());
            assertTrue(tabText(tabs, 1).contains("[value = 3]"));
            assertTrue(tabText(tabs, 1).contains("[value = 7]"));
            views.show(tree.values());
            assertTrue(tabText(tabs, 2).contains("[value = 8]"));
            assertTrue(tabText(tabs, 2).contains("[value = 6]"));
            views.show(array.values());
            assertTrue(tabText(tabs, 3).contains("[0] = 5"));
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
            views.show(step.values());
            assertTrue(tabText(tabs, 1).contains("[value = 42]"));
            assertTrue(tabText(tabs, 1).contains("[value = 7]"));
            assertTrue(tabText(tabs, 1).contains("[0] = 99"));
        });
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

    private String tabText(JTabbedPane tabs, int index) {
        JTabbedPane structure = (JTabbedPane) tabs.getComponentAt(index);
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
