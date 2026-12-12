package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiagramModelTest {
    @Test
    void preservesListReferencesAndCycles() throws Exception {
        ValueSnapshot back = object("next", 1, List.of());
        ValueSnapshot second = object("next", 2, List.of(scalar("val", "7"), back));
        ValueSnapshot first = object("head", 1, List.of(scalar("val", "3"), second));
        ValueSnapshot cursor = object("current", 2, List.of(scalar("val", "7"), back));
        List<ValueSnapshot> values = List.of(first, cursor);
        DiagramModel model = DiagramModel.from(values, DiagramModel.Kind.LIST);

        assertEquals(2, model.nodes.size());
        assertEquals(2, model.nodes.get(1L).links().getFirst().target());
        assertEquals(1, model.nodes.get(2L).links().getFirst().target());
        assertEquals(List.of("head"), model.roots.get(1L));
        assertEquals(List.of("current"), model.roots.get(2L));
        StructureDiagram.Layout layout = StructureDiagram.arrange(model, DiagramModel.Kind.LIST);
        assertTrue(layout.nodes().get(1L).x < layout.nodes().get(2L).x);
        assertNotEquals(Color.WHITE.getRGB(), renderPixel(values, DiagramModel.Kind.LIST,
                layout.nodes().get(1L).x + 4, layout.nodes().get(1L).y + 30));
    }

    @Test
    void positionsTreeBranchesAndShowsArrayCells() throws Exception {
        ValueSnapshot left = tree("left", 2, "3", nil("left"), nil("right"));
        ValueSnapshot right = tree("right", 3, "10", nil("left"), nil("right"));
        ValueSnapshot root = tree("root", 1, "8", left, right);
        DiagramModel tree = DiagramModel.from(List.of(root), DiagramModel.Kind.TREE);
        StructureDiagram.Layout layout = StructureDiagram.arrange(tree, DiagramModel.Kind.TREE);
        assertEquals(3, tree.nodes.size());
        assertTrue(layout.nodes().get(2L).x < layout.nodes().get(1L).x);
        assertTrue(layout.nodes().get(3L).x > layout.nodes().get(1L).x);
        assertTrue(layout.nodes().get(2L).y > layout.nodes().get(1L).y);
        assertNotEquals(Color.WHITE.getRGB(), renderPixel(List.of(root), DiagramModel.Kind.TREE,
                layout.nodes().get(1L).x + 4, layout.nodes().get(1L).y + 30));

        ValueSnapshot array = new ValueSnapshot("numbers", "int[]@4 (length 3)", 4,
                List.of(scalar("[0]", "2"), scalar("[1]", "7"), scalar("[2]", "11")));
        DiagramModel arrays = DiagramModel.from(List.of(array), DiagramModel.Kind.ARRAY);
        assertEquals(List.of("2", "7", "11"), arrays.arrays.getFirst().values());
        StructureDiagram.Layout arrayLayout = StructureDiagram.arrange(arrays, DiagramModel.Kind.ARRAY);
        assertNotEquals(Color.WHITE.getRGB(), renderPixel(List.of(array), DiagramModel.Kind.ARRAY,
                45, arrayLayout.arraysY() + 30));
    }

    @Test
    void arrayListShowsOnlyLiveElementsAndReportsTruncation() {
        ValueSnapshot data = new ValueSnapshot("elementData", "java.lang.Object[]@4 (length 4)", 4,
                List.of(scalar("[0]", "1"), scalar("[1]", "2"), nil("[2]"), nil("[3]")));
        ValueSnapshot list = new ValueSnapshot("list", "java.util.ArrayList@5", 5,
                List.of(scalar("size", "2"), data));
        DiagramModel model = DiagramModel.from(List.of(list), DiagramModel.Kind.LIST);
        assertEquals(List.of("1", "2"), model.arrays.getFirst().values());
        assertEquals("", model.arrays.getFirst().note());

        ValueSnapshot limited = new ValueSnapshot("data", "int[]@6 (length 30)", 6,
                List.of(scalar("[0]", "1"), scalar("...", "29 more elements not captured")));
        assertEquals("29 more elements not captured",
                DiagramModel.from(List.of(limited), DiagramModel.Kind.ARRAY).arrays.getFirst().note());
    }

    private int renderPixel(List<ValueSnapshot> values, DiagramModel.Kind kind, int x, int y) throws Exception {
        int[] pixel = new int[1];
        SwingUtilities.invokeAndWait(() -> {
            StructureDiagram diagram = new StructureDiagram(kind);
            diagram.showSnapshot(values);
            Dimension size = diagram.getPreferredSize();
            diagram.setSize(size);
            BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try {
                diagram.paint(graphics);
            } finally {
                graphics.dispose();
            }
            pixel[0] = image.getRGB(x, y);
        });
        return pixel[0];
    }

    private ValueSnapshot tree(String name, long id, String value, ValueSnapshot left, ValueSnapshot right) {
        return object(name, id, List.of(scalar("val", value), left, right));
    }

    private ValueSnapshot object(String name, long id, List<ValueSnapshot> fields) {
        return new ValueSnapshot(name, "example.Node@" + id, id, fields);
    }

    private ValueSnapshot scalar(String name, String value) {
        return new ValueSnapshot(name, value, 0, List.of());
    }

    private ValueSnapshot nil(String name) {
        return scalar(name, "null");
    }
}
