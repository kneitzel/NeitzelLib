package de.neitzel.fx.docking;

import javafx.geometry.Side;

/** Directions in which a target group permits an adjacent split. */
public enum SplitDirections {
    /** Disables creation of a split adjacent to this group. */
    NONE,
        /** Allows horizontal division into side-by-side groups. */
        HORIZONTAL,
        /** Allows vertical division into stacked groups. */
        VERTICAL,
        /** Allows splitting on either layout axis. */
        ALL;

    /**
     * Tests whether the supplied split direction is permitted.
     *
     * @param side edge determining placement or geometry
     * @return whether the supplied split direction is permitted
     */
    public boolean allows(Side side) {
        return this == ALL || (this == HORIZONTAL && side.isVertical())
                || (this == VERTICAL && side.isHorizontal());
    }
}
