package de.neitzel.grid;

import java.util.*;

/** Pure current-page projection. Capture all eligible scalar values before publishing a page. */
public final class GroupProjection {
    /** Initializes the group projection. */
    private GroupProjection() {}

    /**
     * Associates a grouping key with the caption displayed to the user.
     *
     * @param key typed identity of the projected group
     * @param label display text corresponding to the stored value
     */
    public record Value(FilterValue key, String label) {
        /**
         * Initializes {@code Value} for {@code GroupProjection}.
         *
         * @param key typed identity of the projected group
         * @param label display text corresponding to the stored value
         */
        public Value {
            Objects.requireNonNull(label);
        }
    }

    /**
     * Captures the source row and its grouping values together.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param row source row being read or displayed
     * @param values values retained for the current comparison or presentation
     */
    public record Captured<K, T>(GridRow<K, T> row, Map<String, Value> values) {
        /**
         * Initializes {@code Captured} for {@code GroupProjection}.
         *
         * @param row source row being read or displayed
         * @param values values retained for the current comparison or presentation
         */
        public Captured {
            Objects.requireNonNull(row);
            values = Map.copyOf(values);
        }
    }

    /**
     * Retains rows and column order for building a consistent group projection.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param rows rows participating in this result
     * @param columns column definitions in their declared order
     */
    public record Snapshot<K, T>(List<Captured<K, T>> rows, Map<String, GroupColumn<T>> columns) {
        /**
         * Initializes {@code Snapshot} for {@code GroupProjection}.
         *
         * @param rows rows participating in this result
         * @param columns column definitions in their declared order
         */
        public Snapshot {
            rows = List.copyOf(rows);
            columns = Map.copyOf(columns);
        }
    }

    /**
     * Represents a group heading and its descendant groups or data rows.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param path location or hierarchy used to identify the target
     * @param label display text corresponding to the stored value
     * @param children nested elements in display order
     * @param rows rows participating in this result
     */
    public record Node<K, T>(
            GroupPath path, String label, List<Node<K, T>> children, List<GridRow<K, T>> rows) {
        /**
         * Initializes {@code Node} for {@code GroupProjection}.
         *
         * @param path location or hierarchy used to identify the target
         * @param label display text corresponding to the stored value
         * @param children nested elements in display order
         * @param rows rows participating in this result
         */
        public Node {
            children = List.copyOf(children);
            rows = List.copyOf(rows);
        }

        /**
         * Counts the rows represented by the grouping result.
         *
         * @return number of data rows represented by the group
         */
        public int count() {
            return rows.size();
        }
    }

    /**
     * Captures row keys and group values before projecting a hierarchy.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param rows rows participating in this result
     * @param columns column definitions in their declared order
     * @return row keys and group values before projecting a hierarchy
     */
    public static <K, T> Snapshot<K, T> capture(
            List<GridRow<K, T>> rows, Collection<GroupColumn<T>> columns) {
        Map<String, GroupColumn<T>> mappings = new LinkedHashMap<>();
        for (var c : columns)
            if (mappings.putIfAbsent(c.id(), c) != null)
                throw new IllegalArgumentException("Duplicate group mapping");
        List<Captured<K, T>> captured = new ArrayList<>();
        for (var row : rows) {
            Map<String, Value> values = new LinkedHashMap<>();
            for (var c : columns) {
                FilterValue key = c.read().apply(row.model());
                c.validate(key);
                values.put(c.id(), new Value(key, c.label().apply(key)));
            }
            captured.add(new Captured<>(row, values));
        }
        return new Snapshot<>(captured, mappings);
    }

    /**
     * Builds a group hierarchy from captured row values.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param snapshot state captured before subsequent changes
     * @param order column identifiers in desired display order
     * @return a group hierarchy from captured row values
     */
    public static <K, T> List<Node<K, T>> project(Snapshot<K, T> snapshot, List<String> order) {
        if (new HashSet<>(order).size() != order.size()
                || !snapshot.columns().keySet().containsAll(order))
            throw new IllegalArgumentException("Unknown/repeated grouping column");
        return build(snapshot.rows(), order, 0, null);
    }

    /**
     * Builds the next grouping level from the captured row values.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param rows rows participating in this result
     * @param order column identifiers in desired display order
     * @param depth zero-based nesting level in the grouping hierarchy
     * @param parent enclosing node or owner used for lookup
     * @return the next grouping level from the captured row values
     */
    private static <K, T> List<Node<K, T>> build(
            List<Captured<K, T>> rows, List<String> order, int depth, GroupPath parent) {
        if (depth == order.size()) return List.of();
        String id = order.get(depth);
        Map<FilterValue, List<Captured<K, T>>> buckets = new LinkedHashMap<>();
        for (var row : rows)
            buckets.computeIfAbsent(row.values().get(id).key(), ignored -> new ArrayList<>())
                    .add(row);
        List<FilterValue> keys = new ArrayList<>(buckets.keySet());
        keys.sort(GroupColumn::compare);
        List<Node<K, T>> nodes = new ArrayList<>();
        for (var key : keys) {
            var bucket = buckets.get(key);
            String label = bucket.getFirst().values().get(id).label();
            if (bucket.stream().anyMatch(r -> !r.values().get(id).label().equals(label)))
                throw new IllegalArgumentException("Inconsistent label for group value in " + id);
            GroupPath path =
                    parent == null
                            ? new GroupPath(List.of(new GroupPath.Segment(id, key)))
                            : parent.child(id, key);
            nodes.add(
                    new Node<>(
                            path,
                            label,
                            build(bucket, order, depth + 1, path),
                            bucket.stream().map(Captured::row).toList()));
        }
        return List.copyOf(nodes);
    }

    /**
     * Collects group paths for restoring expansion choices.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param nodes subtrees used to build or inspect the grouped result
     * @return group paths for restoring expansion choices
     */
    public static <K, T> List<GroupPath> paths(List<Node<K, T>> nodes) {
        List<GroupPath> paths = new ArrayList<>();
        for (var node : nodes) {
            paths.add(node.path());
            paths.addAll(paths(node.children()));
        }
        return paths;
    }
}
