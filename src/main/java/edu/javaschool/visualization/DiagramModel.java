package edu.javaschool.visualization;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reconstructs references from detached snapshots, including shared and cyclic nodes. */
final class DiagramModel {
    enum Kind { LIST, TREE, ARRAY }

    record Link(String name, long target, String state) { }
    record Node(long id, String type, String value, List<Link> links) { }
    record ArrayRow(String name, List<String> values, String note) { }

    final Map<Long, Node> nodes;
    final Map<Long, List<String>> roots;
    final List<ArrayRow> arrays;

    private DiagramModel(Map<Long, Node> nodes, Map<Long, List<String>> roots, List<ArrayRow> arrays) {
        this.nodes = Collections.unmodifiableMap(new LinkedHashMap<>(nodes));
        this.roots = Collections.unmodifiableMap(new LinkedHashMap<>(roots));
        this.arrays = List.copyOf(arrays);
    }

    static DiagramModel from(List<ValueSnapshot> values, Kind kind) {
        Map<Long, ValueSnapshot> candidates = new LinkedHashMap<>();
        Map<Long, ValueSnapshot> arrayCandidates = new LinkedHashMap<>();
        for (ValueSnapshot value : values) collect(value, kind, candidates, arrayCandidates);

        Map<Long, Node> nodes = new LinkedHashMap<>();
        for (ValueSnapshot value : candidates.values()) {
            List<Link> links = new ArrayList<>();
            for (String name : kind == Kind.LIST ? List.of("next") : List.of("left", "right")) {
                ValueSnapshot field = field(value, name);
                if (field != null) links.add(new Link(name, field.objectId(), field.value()));
            }
            ValueSnapshot item = null;
            for (String name : List.of("val", "value", "item", "data", "key")) {
                item = field(value, name);
                if (item != null) break;
            }
            nodes.put(value.objectId(), new Node(value.objectId(), typeName(value.value()),
                    item == null ? "(no value field)" : item.value(), List.copyOf(links)));
        }

        Map<Long, Set<String>> labels = new LinkedHashMap<>();
        for (ValueSnapshot value : values) findRoots(value, value.name(), candidates.keySet(), labels);
        Map<Long, List<String>> roots = new LinkedHashMap<>();
        labels.forEach((id, names) -> roots.put(id, List.copyOf(names)));

        List<ArrayRow> arrays = new ArrayList<>();
        for (ValueSnapshot value : arrayCandidates.values()) {
            if (kind == Kind.LIST) {
                ValueSnapshot size = field(value, "size");
                ValueSnapshot elements = field(value, "elementData");
                if (size == null || elements == null) {
                    arrays.add(new ArrayRow(value.name() + " (ArrayList)", List.of(), "Elements not captured"));
                    continue;
                }
                int length = Integer.parseInt(size.value());
                arrays.add(arrayRow(value.name() + " (ArrayList, size " + length + ")", elements, length));
            } else {
                arrays.add(arrayRow(value.name() + " : " + value.value(), value, Integer.MAX_VALUE));
            }
        }
        return new DiagramModel(nodes, roots, arrays);
    }

    private static void collect(ValueSnapshot value, Kind kind, Map<Long, ValueSnapshot> nodes,
                                Map<Long, ValueSnapshot> arrays) {
        boolean recognized = kind == Kind.LIST ? field(value, "next") != null
                : kind == Kind.TREE && field(value, "left") != null && field(value, "right") != null;
        if (recognized && value.objectId() != 0) merge(nodes, value);
        boolean array = kind == Kind.ARRAY && value.value().contains("[]@");
        boolean arrayList = kind == Kind.LIST && value.value().startsWith("java.util.ArrayList@");
        if ((array || arrayList) && value.objectId() != 0) merge(arrays, value);
        for (ValueSnapshot child : value.children()) collect(child, kind, nodes, arrays);
    }

    private static void merge(Map<Long, ValueSnapshot> values, ValueSnapshot value) {
        values.merge(value.objectId(), value,
                (existing, candidate) -> candidate.children().size() > existing.children().size() ? candidate : existing);
    }

    private static void findRoots(ValueSnapshot value, String path, Set<Long> nodes, Map<Long, Set<String>> labels) {
        if (nodes.contains(value.objectId())) {
            labels.computeIfAbsent(value.objectId(), ignored -> new LinkedHashSet<>()).add(path);
            return;
        }
        for (ValueSnapshot child : value.children()) {
            findRoots(child, path + "." + child.name(), nodes, labels);
        }
    }

    private static ArrayRow arrayRow(String name, ValueSnapshot array, int maxElements) {
        List<String> values = new ArrayList<>();
        String note = array.value().contains("(depth limit)") ? "Elements not captured (depth limit)" : "";
        for (ValueSnapshot child : array.children()) {
            if (child.name().startsWith("[") && values.size() < maxElements) values.add(child.value());
            else if (child.name().equals("...")) note = child.value();
        }
        if (maxElements != Integer.MAX_VALUE && values.size() < maxElements) {
            note = (maxElements - values.size()) + " more elements not captured";
        }
        return new ArrayRow(name, List.copyOf(values), note);
    }

    private static ValueSnapshot field(ValueSnapshot value, String name) {
        return value.children().stream().filter(child -> child.name().equals(name)).findFirst().orElse(null);
    }

    private static String typeName(String value) {
        int at = value.indexOf('@');
        String type = at < 0 ? value : value.substring(0, at);
        int dot = Math.max(type.lastIndexOf('.'), type.lastIndexOf('$'));
        return type.substring(dot + 1);
    }
}
