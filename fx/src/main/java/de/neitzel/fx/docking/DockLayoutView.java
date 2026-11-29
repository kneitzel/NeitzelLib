package de.neitzel.fx.docking;

import javafx.geometry.Side;
import javafx.geometry.Rectangle2D;
import java.util.List;

/** Immutable overview published after a completed layout change.
 * @param windows windows observed during this inventory
 */
public record DockLayoutView(List<Window> windows) {
    /**
     * Creates the dock layout view with windows observed during this inventory.
     *
     * @param windows windows observed during this inventory
     */
    public DockLayoutView { windows = List.copyOf(windows); }
    /** Last committed floating-window bounds; main-window geometry belongs to the application.
     * @param id identifier used to look up this entry
     * @param main primary workspace window
     * @param areas named docking regions available to the workspace
     * @param bounds rectangle in logical screen coordinates
     */
    public record Window(DockWindowId id, boolean main, List<Area> areas, Rectangle2D bounds) {
        /**
         * Initializes {@code Window} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param main primary workspace window
         * @param areas named docking regions available to the workspace
         * @param bounds rectangle in logical screen coordinates
         */
        public Window { areas = List.copyOf(areas); }
        /**
         * Initializes {@code Window} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param main primary workspace window
         * @param areas named docking regions available to the workspace
         */
        public Window(DockWindowId id, boolean main, List<Area> areas) { this(id, main, areas, null); }
    }
    /** Preferred side content extent; -1 means that dimension follows the available space.
     * @param id identifier used to look up this entry
     * @param groups groups involved in layout or projection
     * @param root top-level object from which traversal begins
     * @param preferredWidth preferred extent in logical pixels
     * @param preferredHeight preferred extent in logical pixels
     */
    public record Area(DockAreaId id, List<Group> groups, LayoutNode root,
                       double preferredWidth, double preferredHeight) {
        /**
         * Initializes {@code Area} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param groups groups involved in layout or projection
         * @param root top-level object from which traversal begins
         * @param preferredWidth preferred extent in logical pixels
         * @param preferredHeight preferred extent in logical pixels
         */
        public Area { groups = List.copyOf(groups); }
        /**
         * Initializes {@code Area} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param groups groups involved in layout or projection
         * @param root top-level object from which traversal begins
         */
        public Area(DockAreaId id, List<Group> groups, LayoutNode root) {
            this(id, groups, root, -1, -1);
        }
        /**
         * Initializes {@code Area} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param groups groups involved in layout or projection
         */
        public Area(DockAreaId id, List<Group> groups) {
            this(id, groups, groups.isEmpty() ? null : groups.getFirst());
        }
    }
    /** A node exposed by the read-only view of the live docking layout. */
    public sealed interface LayoutNode { }
    /**
     * Exposes the geometry and children of a live split.
     *
     * @param orientation axis along which the children are split
     * @param position position at which the target is placed
     * @param first one of the two ordered children or operands
     * @param second one of the two ordered children or operands
     */
    public record Split(javafx.geometry.Orientation orientation, double position,
                        LayoutNode first, LayoutNode second) implements LayoutNode { }
    /**
     * Exposes the tab order, selection and presentation of a live docking group.
     *
     * @param id identifier used to look up this entry
     * @param tabSide edge on which tab headers appear
     * @param dockableIds stable docking identifiers in tab order
     * @param selectedDockableId identifier of the selected tab
     * @param collapsed whether the group is collapsed to its tab rail
     * @param mode policy controlling behavior for this request
     */
    public record Group(DockGroupId id, Side tabSide, List<DockableId> dockableIds,
                        DockableId selectedDockableId, boolean collapsed, DockGroupMode mode) implements LayoutNode {
        /**
         * Initializes {@code Group} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param tabSide edge on which tab headers appear
         * @param dockableIds stable docking identifiers in tab order
         * @param selectedDockableId identifier of the selected tab
         * @param collapsed whether the group is collapsed to its tab rail
         * @param mode policy controlling behavior for this request
         */
        public Group { dockableIds = List.copyOf(dockableIds); }
        /**
         * Initializes {@code Group} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param tabSide edge on which tab headers appear
         * @param dockableIds stable docking identifiers in tab order
         * @param selectedDockableId identifier of the selected tab
         * @param collapsed whether the group is collapsed to its tab rail
         */
        public Group(DockGroupId id, Side tabSide, List<DockableId> dockableIds,
                     DockableId selectedDockableId, boolean collapsed) {
            this(id, tabSide, dockableIds, selectedDockableId, collapsed, DockGroupMode.DOCKED);
        }
        /**
         * Initializes {@code Group} for {@code DockLayoutView}.
         *
         * @param id identifier used to look up this entry
         * @param tabSide edge on which tab headers appear
         * @param dockableIds stable docking identifiers in tab order
         * @param selectedDockableId identifier of the selected tab
         */
        public Group(DockGroupId id, Side tabSide, List<DockableId> dockableIds, DockableId selectedDockableId) {
            this(id, tabSide, dockableIds, selectedDockableId, false);
        }
    }
}
