package edu.javaschool.visualization;

/** Example program to watch with LiveTracer: bubble sort plus a running sum. */
public class BubbleSortDemo {
    public static void main(String[] args) {
        int[] data = {5, 2, 9, 1, 7};
        int swaps = 0;
        for (int i = 0; i < data.length - 1; i++) {
            for (int j = 0; j < data.length - 1 - i; j++) {
                if (data[j] > data[j + 1]) {
                    int tmp = data[j];
                    data[j] = data[j + 1];
                    data[j + 1] = tmp;
                    swaps++;
                }
            }
        }
        int sum = 0;
        for (int value : data) {
            sum += value;
        }
        System.out.println("sorted=" + java.util.Arrays.toString(data) + " swaps=" + swaps + " sum=" + sum);
    }
}
