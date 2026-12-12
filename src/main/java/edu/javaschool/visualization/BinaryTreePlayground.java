package edu.javaschool.visualization;

public class BinaryTreePlayground {
    public static void main(String[] args) {
        LearningTree tree = new LearningTree();
        tree.insert(8);
        tree.insert(3);
        tree.insert(10);
        tree.insert(6);

        boolean found = tree.contains(6);
        System.out.println("Found 6: " + found);
    }

    static class LearningTree {
        TreeNode root;

        void insert(int value) {
            root = insertAt(root, value);
        }

        TreeNode insertAt(TreeNode node, int value) {
            if (node == null) {
                return new TreeNode(value);
            }
            if (value < node.val) {
                node.left = insertAt(node.left, value);
            } else if (value > node.val) {
                node.right = insertAt(node.right, value);
            }
            return node;
        }

        boolean contains(int value) {
            TreeNode current = root;
            while (current != null) {
                if (value == current.val) {
                    return true;
                }
                if (value < current.val) {
                    current = current.left;
                } else {
                    current = current.right;
                }
            }
            return false;
        }
    }

    static class TreeNode {
        int val;
        TreeNode left;
        TreeNode right;

        TreeNode(int value) {
            val = value;
        }
    }
}
