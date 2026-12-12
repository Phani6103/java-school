package edu.javaschool.visualization;

public class LinkedListPlayground {
    public static void main(String[] args) {
        LearningList list = new LearningList();
        list.append(3);
        list.append(7);
        list.append(5);

        int total = list.sum();
        System.out.println("List total: " + total);
    }

    static class LearningList {
        ListNode head;

        void append(int value) {
            ListNode added = new ListNode(value);
            if (head == null) {
                head = added;
                return;
            }

            ListNode current = head;
            while (current.next != null) {
                current = current.next;
            }
            current.next = added;
        }

        int sum() {
            int total = 0;
            ListNode current = head;
            while (current != null) {
                total += current.val;
                current = current.next;
            }
            return total;
        }
    }

    static class ListNode {
        int val;
        ListNode next;

        ListNode(int value) {
            val = value;
        }
    }
}
