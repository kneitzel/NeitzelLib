package de.neitzel.grid;

import java.util.*;

/** Owner-thread expansion history retaining scalar paths, never rows/models. */
public final class GroupExpansion {
    /** Explicit expansion decisions indexed by group path. */
    private final LinkedHashMap<GroupPath, Boolean> choices = new LinkedHashMap<>();
    /** State observed before applying the pending change. */
    private Set<GroupPath> current = Set.of();
    /** Initial expansion policy for group paths without a saved choice. */
    private boolean defaultCollapsed;
    /** Maximum number of inactive group choices kept for later reuse. */
    private int inactiveLimit;

    /**
     * Creates the group expansion with initial expansion policy for group paths without a saved choice, maximum number of inactive group choices kept for later reuse.
     *
     * @param defaultCollapsed initial expansion policy for group paths without a saved choice
     * @param inactiveLimit maximum number of inactive group choices kept for later reuse
     */
    public GroupExpansion(boolean defaultCollapsed, int inactiveLimit) {
        configure(defaultCollapsed, inactiveLimit);
    }

    /**
     * Sets the default group expansion and size limit for inactive history.
     *
     * @param collapsed whether the group is collapsed to its tab rail
     * @param limit maximum number of entries to return
     */
    public void configure(boolean collapsed, int limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative expansion history capacity");
        defaultCollapsed = collapsed;
        inactiveLimit = limit;
        trim();
    }

    /**
     * Resolves the explicit or default expansion state of a group path.
     *
     * @param path location or hierarchy used to identify the target
     * @return {@code true} when {@code choices.getOrDefault(path, !defaultCollapsed)} evaluates to true
     */
    public boolean expanded(GroupPath path) {
        return choices.getOrDefault(path, !defaultCollapsed);
    }

    /**
     * Records a user's expansion choice for a group path.
     *
     * @param path location or hierarchy used to identify the target
     * @param expanded whether to show the group's children
     */
    public void set(GroupPath path, boolean expanded) {
        choices.remove(path);
        choices.put(path, expanded);
        trim();
    }

    /**
     * Reads the expansion decision for a current group path.
     *
     * @param paths group paths present in the current projection
     */
    public void current(Collection<GroupPath> paths) {
        current = Set.copyOf(paths);
        for (var path : paths)
            if (choices.containsKey(path)) {
                boolean choice = choices.remove(path);
                choices.put(path, choice);
            }
        trim();
    }

    /**
     * Captures the current state for use independently of later changes.
     *
     * @return the current state for use independently of later changes
     */
    public List<GroupingSetup.Choice> snapshot() {
        return choices.entrySet().stream()
                .map(e -> new GroupingSetup.Choice(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * Reinstates compatible expansion choices from the saved setup.
     *
     * @param saved previously captured configuration used for restore
     */
    public void restore(List<GroupingSetup.Choice> saved) {
        choices.clear();
        saved.forEach(c -> choices.put(c.path(), c.expanded()));
        trim();
    }

    /** Clears explicitly retained expansion choices. */
    public void reset() {
        choices.clear();
    }

    /** Evicts excess inactive group choices from expansion history. */
    private void trim() {
        int inactive = (int) choices.keySet().stream().filter(p -> !current.contains(p)).count();
        for (var iterator = choices.keySet().iterator();
                inactive > inactiveLimit && iterator.hasNext(); ) {
            if (!current.contains(iterator.next())) {
                iterator.remove();
                inactive--;
            }
        }
    }
}
