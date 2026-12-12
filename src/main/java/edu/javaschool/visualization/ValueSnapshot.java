package edu.javaschool.visualization;

import com.sun.jdi.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/** A detached, bounded view of a value, safe to retain after the VM resumes. */
public record ValueSnapshot(String name, String value, long objectId, List<ValueSnapshot> children) {
    private static final int MAX_NODES = 120;
    private static final int MAX_DEPTH = 8;
    private static final int MAX_ITEMS = 20;
    private static final Set<String> BOXED_PRIMITIVES = Set.of("java.lang.Integer", "java.lang.Long",
            "java.lang.Short", "java.lang.Byte", "java.lang.Double", "java.lang.Float",
            "java.lang.Boolean", "java.lang.Character");

    public ValueSnapshot {
        children = List.copyOf(children);
    }

    static List<ValueSnapshot> capture(ThreadReference thread) throws IncompatibleThreadStateException {
        List<Draft> roots = new ArrayList<>();
        Queue<Draft> pending = new ArrayDeque<>();
        int[] budget = {MAX_NODES};
        for (StackFrame frame : thread.frames()) {
            if (budget[0] <= 0) break;
            String type = frame.location().declaringType().name();
            if (type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("sun.")) continue;
            String prefix = frame.location().method().name() + ": ";
            if (frame.thisObject() != null) {
                roots.add(capture(prefix + "this", frame.thisObject(), 0, Set.of(), budget, pending));
            }
            try {
                for (LocalVariable variable : frame.visibleVariables()) {
                    if (budget[0] <= 0) break;
                    roots.add(capture(prefix + variable.name(), frame.getValue(variable), 0, Set.of(), budget, pending));
                }
            } catch (AbsentInformationException e) {
                roots.add(new Draft(prefix + "locals", "Debug information unavailable", 0));
            }
        }
        if (budget[0] <= 0) {
            roots.add(new Draft("...", "Snapshot limit reached", 0));
        }
        while (!pending.isEmpty()) expand(pending.remove(), budget, pending);
        return roots.stream().map(Draft::freeze).toList();
    }

    private static Draft capture(String name, Value value, int depth, Set<Long> ancestors,
                                 int[] budget, Queue<Draft> pending) {
        budget[0]--;
        if (value == null) return new Draft(name, "null", 0);
        if (value instanceof StringReference string) {
            return new Draft(name, quote(string.value()), string.uniqueID());
        }
        if (!(value instanceof ObjectReference object)) {
            return new Draft(name, value.toString(), 0);
        }
        long id = object.uniqueID();
        if (isBoxedPrimitive(object.referenceType().name())) {
            Field field = object.referenceType().fieldByName("value");
            if (field != null) {
                return new Draft(name, object.getValue(field).toString(), id);
            }
        }
        String display = object.referenceType().name() + "@" + id;
        if (object instanceof ArrayReference array) display += " (length " + array.length() + ")";
        if (ancestors.contains(id)) return new Draft(name, display + " (cycle)", id);
        if (depth >= MAX_DEPTH) return new Draft(name, display + " (depth limit)", id);
        Set<Long> path = new HashSet<>(ancestors);
        path.add(id);
        Draft draft = new Draft(name, display, id);
        draft.object = object;
        draft.depth = depth;
        draft.path = path;
        pending.add(draft);
        return draft;
    }

    private static void expand(Draft draft, int[] budget, Queue<Draft> pending) {
        if (draft.object instanceof ArrayReference array) {
            int count = Math.min(array.length(), MAX_ITEMS);
            int i = 0;
            for (; i < count && budget[0] > 0; i++) {
                draft.children.add(capture("[" + i + "]", array.getValue(i), draft.depth + 1,
                        draft.path, budget, pending));
            }
            if (array.length() > i) {
                draft.children.add(new Draft("...", (array.length() - i) + " more elements not captured", 0));
            }
        } else {
            int count = 0;
            for (Field field : draft.object.referenceType().allFields()) {
                if (field.isStatic() || field.isSynthetic()) continue;
                if (count++ == MAX_ITEMS || budget[0] <= 0) {
                    draft.children.add(new Draft("...", "Field or snapshot limit reached", 0));
                    break;
                }
                draft.children.add(capture(field.name(), draft.object.getValue(field), draft.depth + 1,
                        draft.path, budget, pending));
            }
        }
    }

    private static final class Draft {
        final String name;
        final String value;
        final long objectId;
        final List<Draft> children = new ArrayList<>();
        ObjectReference object;
        int depth;
        Set<Long> path;

        Draft(String name, String value, long objectId) {
            this.name = name;
            this.value = value;
            this.objectId = objectId;
        }

        ValueSnapshot freeze() {
            return new ValueSnapshot(name, value, objectId, children.stream().map(Draft::freeze).toList());
        }
    }

    private static boolean isBoxedPrimitive(String type) {
        return BOXED_PRIMITIVES.contains(type);
    }

    static String quote(String value) {
        return value.length() > 256 ? "\"" + value.substring(0, 256) + "...\" (truncated)" : "\"" + value + "\"";
    }
}
