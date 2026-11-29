package de.neitzel.grid;

import java.util.*;

/** Stable typed identity, independent of labels, page position and row identity.
 * @param segments ordered column and value pairs identifying a group path
 */
public record GroupPath(List<Segment> segments) {
    /**
     * Identifies a grouping level by column and typed value.
     *
     * @param columnId identifier of the column in the query schema
     * @param value typed column value identifying the group at this level
     */
    public record Segment(String columnId, FilterValue value) {
        /**
         * Initializes {@code Segment} for {@code GroupPath}.
         *
         * @param columnId identifier of the column in the query schema
         * @param value typed column value identifying the group at this level
         */
        public Segment {
            Checks.id(columnId);
        }
    }

    /**
     * Creates the group path with ordered column and value pairs identifying a group path.
     *
     * @param segments ordered column and value pairs identifying a group path
     */
    public GroupPath {
        segments = List.copyOf(segments);
        if (segments.isEmpty()) throw new IllegalArgumentException("Empty group path");
        Set<String> seen = new HashSet<>();
        for (var segment : segments)
            if (!seen.add(segment.columnId()))
                throw new IllegalArgumentException("Repeated group column");
    }

    /**
     * Extends this path with a column and one grouping value.
     *
     * @param column column definition or identifier for the target value
     * @param value typed column value identifying the group at this level
     * @return new path with the requested column and typed value appended
     */
    public GroupPath child(String column, FilterValue value) {
        var next = new ArrayList<>(segments);
        next.add(new Segment(column, value));
        return new GroupPath(next);
    }
}
