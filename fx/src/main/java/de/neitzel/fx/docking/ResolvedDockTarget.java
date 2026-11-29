package de.neitzel.fx.docking;

/** Concrete placement checked against the current layout, without allocating IDs. */
public sealed interface ResolvedDockTarget {
    /**
     * Resolved placement requiring a separate window.
     *
     * @param bounds rectangle in logical screen coordinates
     */
    record Detachment(javafx.geometry.Rectangle2D bounds) implements ResolvedDockTarget { }
    /**
     * Resolved placement requiring a sibling group on the chosen side.
     *
     * @param groupId stable identifier of the group receiving the operation
     * @param side edge determining placement or geometry
     */
    record Split(DockGroupId groupId, javafx.geometry.Side side) implements ResolvedDockTarget { }
    /**
     * Resolved insertion point in an existing group's tab order.
     *
     * @param groupId stable identifier of the group receiving the operation
     * @param index zero-based position within the ordered items
     */
    record Insertion(DockGroupId groupId, int index) implements ResolvedDockTarget { }
}
