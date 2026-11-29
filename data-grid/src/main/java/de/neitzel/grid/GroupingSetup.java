package de.neitzel.grid;

import java.util.*;

/** Committed grouping preferences. Choices are ordered least-recently to most-recently used.
 * @param columns column definitions in their declared order
 * @param choices explicit expansion or selection decisions to retain
 */
public record GroupingSetup(List<String> columns, List<Choice> choices) {
    /**
     * Stores the expansion decision for one stable group path.
     *
     * @param path location or hierarchy used to identify the target
     * @param expanded whether to show the group's children
     */
    public record Choice(GroupPath path, boolean expanded) {
        /**
         * Initializes {@code Choice} for {@code GroupingSetup}.
         *
         * @param path location or hierarchy used to identify the target
         * @param expanded whether to show the group's children
         */
        public Choice {
            Objects.requireNonNull(path);
        }
    }

    /**
     * Creates the grouping setup with column definitions in their declared order, explicit expansion or selection decisions to retain.
     *
     * @param columns column definitions in their declared order
     * @param choices explicit expansion or selection decisions to retain
     */
    public GroupingSetup {
        columns = List.copyOf(columns);
        choices = List.copyOf(choices);
        Set<String> ids = new HashSet<>();
        for (String id : columns) {
            Checks.id(id);
            if (!ids.add(id)) throw new IllegalArgumentException("Repeated grouping column");
        }
        Set<GroupPath> paths = new HashSet<>();
        for (var choice : choices)
            if (!paths.add(choice.path()))
                throw new IllegalArgumentException("Repeated expansion choice");
    }

    /**
     * Creates a grouping setup without grouping columns or recorded expansions.
     *
     * @return a grouping setup without grouping columns or recorded expansions
     */
    public static GroupingSetup empty() {
        return new GroupingSetup(List.of(), List.of());
    }
}
