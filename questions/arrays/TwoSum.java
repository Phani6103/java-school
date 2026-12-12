import java.util.Arrays;

public class TwoSum {
    public static void main(String[] args) {
        int[] numbers = {2, 7, 11, 15};
        int target = 9;
        int[] answer = findPair(numbers, target);
        System.out.println("Indices: " + Arrays.toString(answer));
    }

    static int[] findPair(int[] numbers, int target) {
        for (int first = 0; first < numbers.length; first++) {
            for (int second = first + 1; second < numbers.length; second++) {
                if (numbers[first] + numbers[second] == target) {
                    return new int[]{first, second};
                }
            }
        }
        return new int[0];
    }
}
