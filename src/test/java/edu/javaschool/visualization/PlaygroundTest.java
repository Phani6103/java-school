package edu.javaschool.visualization;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaygroundTest {
    @Test
    void listAppendAndSum() {
        var list = new LinkedListPlayground.LearningList();
        assertEquals(0, list.sum());
        list.append(3);
        list.append(7);
        list.append(5);

        assertEquals(15, list.sum());
        assertEquals(7, list.head.next.val);
        assertEquals(5, list.head.next.next.val);
        assertNull(list.head.next.next.next);
    }

    @Test
    void treeInsertAndSearch() {
        var tree = new BinaryTreePlayground.LearningTree();
        assertFalse(tree.contains(6));
        tree.insert(8);
        tree.insert(3);
        tree.insert(10);
        tree.insert(6);
        tree.insert(6);

        assertEquals(6, tree.root.left.right.val);
        assertNull(tree.root.left.right.left);
        assertNull(tree.root.left.right.right);
        assertTrue(tree.contains(6));
        assertFalse(tree.contains(7));
    }
}
