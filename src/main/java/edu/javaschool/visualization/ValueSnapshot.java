package edu.javaschool.visualization;

import com.sun.jdi.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
        List<ValueSnapshot> roots = new ArrayList<>();
        int[] budget = {MAX_NODES};
        for (StackFrame frame : thread.frames()) {
            if (budget[0] <= 0) break;
            String type = frame.location().declaringType().name();
            if (type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("sun.")) continue;
            String prefix = frame.location().method().name() + ": ";
            if (frame.thisObject() != null) {
                roots.add(capture(prefix + "this", frame.thisObject(), 0, new HashSet<>(), budget));
            }
            try {
                for (LocalVariable variable : frame.visibleVariables()) {
                    if (budget[0] <= 0) break;
                    roots.add(capture(prefix + variable.name(), frame.getValue(variable), 0, new HashSet<>(), budget));
                }
            } catch (AbsentInformationException e) {
                roots.add(new ValueSnapshot(prefix + "locals", "Debug information unavailable", 0, List.of()));
            }
        }
        if (budget[0] <= 0) {
            roots.add(new ValueSnapshot("...", "Snapshot limit reached", 0, List.of()));
        }
        return List.copyOf(roots);
    }

    private static ValueSnapshot capture(String name, Value value, int depth, Set<Long> path, int[] budget) {
        if (budget[0]-- <= 0) return new ValueSnapshot(name, "Snapshot limit reached", 0, List.of());
        if (value == null) return new ValueSnapshot(name, "null", 0, List.of());
        if (value instanceof StringReference string) {
            return new ValueSnapshot(name, quote(string.value()), string.uniqueID(), List.of());
        }
        if (!(value instanceof ObjectReference object)) {
            return new ValueSnapshot(name, value.toString(), 0, List.of());
        }
        long id = object.uniqueID();
        if (isBoxedPrimitive(object.referenceType().name())) {
            Field field = object.referenceType().fieldByName("value");
            if (field != null) {
                return new ValueSnapshot(name, object.getValue(field).toString(), id, List.of());
            }
        }
        String display = object.referenceType().name() + "@" + id;
        if (object instanceof ArrayReference array) display += " (length " + array.length() + ")";
        if (!path.add(id)) return new ValueSnapshot(name, display + " (cycle)", id, List.of());
        if (depth >= MAX_DEPTH) {
            path.remove(id);
            return new ValueSnapshot(name, display + " (depth limit)", id, List.of());
        }
        List<ValueSnapshot> children = new ArrayList<>();
        if (object instanceof ArrayReference array) {
            int count = Math.min(array.length(), MAX_ITEMS);
            int i = 0;
            for (; i < count && budget[0] > 0; i++) {
                children.add(capture("[" + i + "]", array.getValue(i), depth + 1, path, budget));
            }
            if (array.length() > i) {
                children.add(new ValueSnapshot("...", (array.length() - i) + " more elements not captured", 0, List.of()));
            }
        } else if (expandable(object.referenceType().name())) {
            int count = 0;
            for (Field field : object.referenceType().allFields()) {
                if (field.isStatic() || field.isSynthetic()) continue;
                if (count++ == MAX_ITEMS || budget[0] <= 0) {
                    children.add(new ValueSnapshot("...", "Field or snapshot limit reached", 0, List.of()));
                    break;
                }
                children.add(capture(field.name(), object.getValue(field), depth + 1, path, budget));
            }
        }
        path.remove(id);
        return new ValueSnapshot(name, display, id, children);
    }

    private static boolean expandable(String type) {
        return !(type.startsWith("java.") || type.startsWith("javax.") || type.startsWith("jdk.")
                || type.startsWith("sun.") || type.startsWith("com.sun."))
                || type.equals("java.util.LinkedList") || type.equals("java.util.LinkedList$Node")
                || type.equals("java.util.ArrayList");
    }

    private static boolean isBoxedPrimitive(String type) {
        return BOXED_PRIMITIVES.contains(type);
    }

    static String quote(String value) {
        return value.length() > 256 ? "\"" + value.substring(0, 256) + "...\" (truncated)" : "\"" + value + "\"";
    }
}
