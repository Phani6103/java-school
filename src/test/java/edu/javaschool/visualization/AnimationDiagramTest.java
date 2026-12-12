package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnimationDiagramTest {
    @Test
    void representsScalarsArraysSharedReferencesAndCyclesTogether() throws Exception {
        ValueSnapshot cycle = new ValueSnapshot("[1]", "example.Node@1 (cycle)", 1, List.of());
        ValueSnapshot array = new ValueSnapshot("items", "java.lang.Object[]@2 (length 2)", 2,
                List.of(new ValueSnapshot("[0]", "7", 0, List.of()), cycle));
        ValueSnapshot node = new ValueSnapshot("main: node", "example.Node@1", 1,
                List.of(new ValueSnapshot("name", "\"A\"", 3, List.of()), array));
        ValueSnapshot alias = new ValueSnapshot("main: alias", "example.Node@1", 1, List.of());
        ValueSnapshot count = new ValueSnapshot("main: count", "2", 0, List.of());
        List<ValueSnapshot> values = List.of(node, alias, count);

        AnimationDiagram.Graph graph = AnimationDiagram.Graph.from(values);
        assertEquals(3, graph.roots().size());
        assertEquals(2, graph.objects().size());
        assertEquals("items", graph.objects().get(1L).children().get(1).name());
        assertEquals("7", graph.objects().get(2L).children().getFirst().value());
        assertEquals(1, graph.objects().get(2L).children().get(1).objectId());

        SwingUtilities.invokeAndWait(() -> {
            StructureViews views = new StructureViews();
            JTabbedPane tabs = new JTabbedPane();
            views.addTabs(tabs);
            assertEquals("Memory", tabs.getTitleAt(tabs.getSelectedIndex()));
            views.show(values, "main");
            AnimationDiagram diagram = (AnimationDiagram) ((JScrollPane) tabs.getComponentAt(0))
                    .getViewport().getView();
            Dimension size = diagram.getPreferredSize();
            diagram.setSize(size);
            BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try {
                diagram.paint(graphics);
            } finally {
                graphics.dispose();
            }
            assertNotEquals(Color.WHITE.getRGB(), image.getRGB(25, 85));
            assertNotEquals(Color.WHITE.getRGB(), image.getRGB(275, 85));
        });
    }

    @Test
    void updatesAndRestoresTheDisplayedState() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AnimationDiagram diagram = new AnimationDiagram();
            List<ValueSnapshot> first = List.of(new ValueSnapshot("main: count", "1", 0, List.of()));
            List<ValueSnapshot> second = List.of(new ValueSnapshot("main: count", "2", 0, List.of()));
            int[] initial = render(diagram, first);
            assertFalse(java.util.Arrays.equals(initial, render(diagram, second)));
            assertArrayEquals(initial, render(diagram, first));
        });
    }

    @Test
    void placesObjectsReferencedByLocalsBeforeNestedObjects() {
        ValueSnapshot nested = new ValueSnapshot("task", "example.Task@2", 2, List.of());
        ValueSnapshot executor = new ValueSnapshot("main: executor", "example.Executor@1", 1, List.of(nested));
        ValueSnapshot future = new ValueSnapshot("main: future", "example.Future@3", 3, List.of());
        AnimationDiagram.Graph graph = AnimationDiagram.Graph.from(List.of(executor, future));
        assertEquals(List.of(1L, 3L, 2L), List.copyOf(graph.objects().keySet()));
    }

    private int[] render(AnimationDiagram diagram, List<ValueSnapshot> values) {
        diagram.showSnapshot(values, "main");
        Dimension size = diagram.getPreferredSize();
        diagram.setSize(size);
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            diagram.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image.getRGB(0, 0, size.width, size.height, null, 0, size.width);
    }
}
