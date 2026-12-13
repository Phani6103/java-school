package edu.javaschool.visualization;

import java.util.List;
import java.util.Optional;

/** Interprets snapshots from the explicit CompletableFuture comparison example. */
final class FutureLesson {
    private static final String EXAMPLE = "edu.javaschool.visualization.ExecutorServiceDemo";
    private static final String PREFIX = "demonstrateCompletableFutureErrorHandling: ";
    private static final String FUTURE = "java.util.concurrent.CompletableFuture@";
    private static final String ALT_RESULT = "java.util.concurrent.CompletableFuture$AltResult@";

    enum State { NOT_VISIBLE, PENDING, SUCCEEDED, FAILED, UNAVAILABLE }
    record Outcome(State state, String detail) { }
    record Comparison(Outcome input, Outcome exceptionally, Outcome handle, Outcome whenComplete) { }

    static Optional<Comparison> from(String target, List<ValueSnapshot> values) {
        if (!EXAMPLE.equals(target)) return Optional.empty();
        Optional<ValueSnapshot> input = variable(values, "failedTask");
        if (input.isEmpty()) return Optional.empty();
        return Optional.of(new Comparison(outcome(input), outcome(variable(values, "recoveryStage")),
                outcome(variable(values, "handleStage")), outcome(variable(values, "observedStage"))));
    }

    private static Optional<ValueSnapshot> variable(List<ValueSnapshot> values, String name) {
        return values.stream().filter(value -> value.name().equals(PREFIX + name)).findFirst();
    }

    private static Outcome outcome(Optional<ValueSnapshot> variable) {
        if (variable.isEmpty()) return new Outcome(State.NOT_VISIBLE, "Not visible yet");
        ValueSnapshot future = variable.get();
        if (!future.value().startsWith(FUTURE)) return new Outcome(State.UNAVAILABLE, "State not captured");
        Optional<ValueSnapshot> result = field(future, "result");
        if (result.isEmpty()) return new Outcome(State.UNAVAILABLE, "State not captured");
        ValueSnapshot value = result.get();
        if (value.value().equals("null")) return new Outcome(State.PENDING, "Not completed yet");
        if (!value.value().startsWith(ALT_RESULT)) return new Outcome(State.SUCCEEDED, value.value());
        Optional<ValueSnapshot> exception = field(value, "ex");
        if (exception.isEmpty()) return new Outcome(State.UNAVAILABLE, "Completion details not captured");
        if (exception.get().value().equals("null")) return new Outcome(State.SUCCEEDED, "null");
        ValueSnapshot error = exception.get();
        String type = error.value();
        int at = type.indexOf('@');
        if (at >= 0) type = type.substring(0, at);
        type = type.substring(type.lastIndexOf('.') + 1);
        String detail = field(error, "detailMessage").map(ValueSnapshot::value)
                .filter(message -> !message.equals("null")).map(message -> ": " + message).orElse("");
        return new Outcome(State.FAILED, type + detail);
    }

    private static Optional<ValueSnapshot> field(ValueSnapshot value, String name) {
        return value.children().stream().filter(child -> child.name().equals(name)).findFirst();
    }
}
