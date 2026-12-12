package edu.javaschool.visualization;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Displays detached object snapshots without querying the running VM. */
final class StructureViews {
    private final AnimationDiagram animation = new AnimationDiagram();
    private final JTree objects = tree();
    private final JTree lists = tree();
    private final JTree trees = tree();
    private final JTree arrays = tree();
    private final StructureDiagram listDiagram = new StructureDiagram(DiagramModel.Kind.LIST);
    private final StructureDiagram treeDiagram = new StructureDiagram(DiagramModel.Kind.TREE);
    private final StructureDiagram arrayDiagram = new StructureDiagram(DiagramModel.Kind.ARRAY);

    void addTabs(JTabbedPane tabs) {
        tabs.addTab("Memory", new JScrollPane(animation));
        tabs.addTab("Objects", new JScrollPane(objects));
        tabs.addTab("List", structureTab(listDiagram, lists));
        tabs.addTab("Tree", structureTab(treeDiagram, trees));
        tabs.addTab("Arrays", structureTab(arrayDiagram, arrays));
    }

    void show(List<ValueSnapshot> values, String threadName) {
        animation.showSnapshot(values, threadName);
        DefaultMutableTreeNode all = new DefaultMutableTreeNode("Stack variables and objects");
        DefaultMutableTreeNode list = new DefaultMutableTreeNode("Lists");
        DefaultMutableTreeNode tree = new DefaultMutableTreeNode("Binary trees (left / right)");
        DefaultMutableTreeNode array = new DefaultMutableTreeNode("Arrays");
        Set<Long> listIds = new HashSet<>();
        Set<Long> treeIds = new HashSet<>();
        Set<Long> arrayIds = new HashSet<>();
        for (ValueSnapshot value : values) {
            all.add(fullNode(value));
            find(value, list, tree, array, listIds, treeIds, arrayIds);
        }
        set(objects, all, "No captured values");
        set(lists, list, "No ArrayList or linked nodes (with a 'next' field) in the captured stack.");
        set(trees, tree, "No binary tree nodes yet (fields must include 'left' and 'right').");
        set(arrays, array, "No arrays in the captured stack.");
        listDiagram.showSnapshot(values);
        treeDiagram.showSnapshot(values);
        arrayDiagram.showSnapshot(values);
    }

    private static JTabbedPane structureTab(StructureDiagram diagram, JTree details) {
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Diagram", new JScrollPane(diagram));
        tabs.addTab("Details", new JScrollPane(details));
        return tabs;
    }

    private static void find(ValueSnapshot value, DefaultMutableTreeNode lists, DefaultMutableTreeNode trees,
                             DefaultMutableTreeNode arrays, Set<Long> listIds, Set<Long> treeIds, Set<Long> arrayIds) {
        boolean listNode = field(value, "next") != null;
        boolean treeNode = field(value, "left") != null && field(value, "right") != null;
        boolean array = value.value().contains("[]@");
        if (value.value().startsWith("java.util.ArrayList@") && listIds.add(value.objectId())) {
            lists.add(arrayListNode(value));
        }
        if (listNode && listIds.add(value.objectId())) lists.add(structureNode(value, true));
        if (treeNode && treeIds.add(value.objectId())) trees.add(structureNode(value, false));
        if (array && arrayIds.add(value.objectId())) arrays.add(fullNode(value));
        for (ValueSnapshot child : value.children()) {
            if (!(listNode && child.name().equals("next")) && !(treeNode
                    && (child.name().equals("left") || child.name().equals("right")))) {
                find(child, lists, trees, arrays, listIds, treeIds, arrayIds);
            }
        }
    }

    private static DefaultMutableTreeNode arrayListNode(ValueSnapshot value) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(value.name() + " : " + value.value());
        ValueSnapshot size = field(value, "size");
        ValueSnapshot elements = field(value, "elementData");
        if (size == null || elements == null) {
            node.add(new DefaultMutableTreeNode("Elements not captured (snapshot limit)"));
            return node;
        }
        int length = Integer.parseInt(size.value());
        node.add(new DefaultMutableTreeNode("size = " + length));
        int shown = 0;
        for (ValueSnapshot element : elements.children()) {
            if (!element.name().startsWith("[") || shown >= length) break;
            node.add(fullNode(element));
            shown++;
        }
        if (shown < length) {
            node.add(new DefaultMutableTreeNode((length - shown) + " more elements not captured"));
        }
        return node;
    }

    private static DefaultMutableTreeNode structureNode(ValueSnapshot value, boolean list) {
        ValueSnapshot item = field(value, "val");
        if (item == null) item = field(value, "value");
        if (item == null) item = field(value, "item");
        if (item == null) item = field(value, "data");
        if (item == null) item = field(value, "key");
        String label = value.name() + " : " + value.value();
        if (item != null) label += "  [value = " + item.value() + "]";
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(label);
        for (String name : list ? List.of("next") : List.of("left", "right")) {
            ValueSnapshot child = field(value, name);
            if (child != null) {
                node.add(field(child, list ? "next" : "left") != null
                        ? structureNode(child, list) : fullNode(child));
            }
        }
        return node;
    }

    private static ValueSnapshot field(ValueSnapshot value, String name) {
        return value.children().stream().filter(child -> child.name().equals(name)).findFirst().orElse(null);
    }

    private static DefaultMutableTreeNode fullNode(ValueSnapshot value) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(value.name() + " = " + value.value());
        value.children().forEach(child -> node.add(fullNode(child)));
        return node;
    }

    private static JTree tree() {
        return new JTree(new DefaultMutableTreeNode("Waiting for the first step"));
    }

    private static void set(JTree tree, DefaultMutableTreeNode root, String emptyMessage) {
        if (root.getChildCount() == 0) root.add(new DefaultMutableTreeNode(emptyMessage));
        tree.setModel(new DefaultTreeModel(root));
        for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
    }
}
