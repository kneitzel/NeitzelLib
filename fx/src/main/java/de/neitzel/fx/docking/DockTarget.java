package de.neitzel.fx.docking;

import java.util.Objects;
import javafx.geometry.Side;

/** A destination for a Dockable. */
public sealed interface DockTarget {
    /**
     * Requests placement into a named docking area.
     *
     * @param id identifier used to look up this entry
     * @return placement targeting the named area
     */
    static DockTarget area(String id) { return new Area(new DockAreaId(id)); }
    /**
     * Requests placement into a named docking area.
     *
     * @param id identifier used to look up this entry
     * @return placement targeting the named area
     */
    static DockTarget area(DockAreaId id) { return new Area(id); }
    /**
     * Requests insertion at the specified position within a docking group.
     *
     * @param id identifier used to look up this entry
     * @param position position at which the target is placed
     * @return placement at the specified tab position in a group
     */
    static DockTarget group(DockGroupId id, TabPosition position) { return new Group(id, position); }
    /**
     * Requests insertion at the specified position within a docking group.
     *
     * @param id identifier used to look up this entry
     * @return placement at the specified tab position in a group
     */
    static DockTarget group(DockGroupId id) { return group(id, TabPosition.append()); }
    /**
     * Requests a sibling group on the selected side of a docking group.
     *
     * @param id identifier used to look up this entry
     * @param side edge determining placement or geometry
     * @return placement creating a group adjacent to the reference group
     */
    static DockTarget split(DockGroupId id, Side side) { return new Split(id, side); }
    /**
     * Requests a detached window with optional initial bounds.
     *
     * @return placement in a separate floating window
     */
    static DockTarget floating() { return new Floating(null); }
    /**
     * Requests a detached window with optional initial bounds.
     *
     * @param bounds rectangle in logical screen coordinates
     * @return placement in a separate floating window
     */
    static DockTarget floating(javafx.geometry.Rectangle2D bounds) {
        return new Floating(Objects.requireNonNull(bounds, "bounds"));
    }
    /**
     * Requests the remembered destination of a detached dockable.
     *
     * @return placement using the remembered main-window destination
     */
    static DockTarget returnToMain() { return new ReturnToMain(); }
    /**
     * Requests placement in a separate floating window.
     *
     * @param bounds rectangle in logical screen coordinates
     */
    record Floating(javafx.geometry.Rectangle2D bounds) implements DockTarget { }
    /** Requests placement back in the main workspace. */
    record ReturnToMain() implements DockTarget { }
    /**
     * Requests a new sibling group on the indicated side of an existing group.
     *
     * @param id identifier used to look up this entry
     * @param side edge determining placement or geometry
     */
    record Split(DockGroupId id, Side side) implements DockTarget {
        /**
         * Initializes {@code Split} for {@code DockTarget}.
         *
         * @param id identifier used to look up this entry
         * @param side edge determining placement or geometry
         */
        public Split { Objects.requireNonNull(id, "id"); Objects.requireNonNull(side, "side"); }
    }
    /**
     * Requests placement in a named docking area.
     *
     * @param id identifier used to look up this entry
     */
    record Area(DockAreaId id) implements DockTarget {
        /**
         * Initializes {@code Area} for {@code DockTarget}.
         *
         * @param id identifier used to look up this entry
         */
        public Area { Objects.requireNonNull(id, "id"); }
    }
    /**
     * Requests insertion into a particular tab group.
     *
     * @param id identifier used to look up this entry
     * @param position position at which the target is placed
     */
    record Group(DockGroupId id, TabPosition position) implements DockTarget {
        /**
         * Initializes {@code Group} for {@code DockTarget}.
         *
         * @param id identifier used to look up this entry
         * @param position position at which the target is placed
         */
        public Group {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(position, "position");
        }
    }
}
