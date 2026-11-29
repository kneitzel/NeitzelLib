package de.neitzel.fx.docking;

import java.util.Objects;

/** Stable relative insertion position in a tab group. */
public sealed interface TabPosition {
    /**
     * Places the incoming tab after the existing tabs.
     *
     * @return the resulting tab position
     */
    static TabPosition append() { return new Append(); }
    /**
     * Defines a tab insertion position relative to a named tab.
     *
     * @param id identifier used to look up this entry
     * @return the resulting tab position
     */
    static TabPosition before(DockableId id) { return new Before(id); }
    /**
     * Defines a tab insertion position relative to a named tab.
     *
     * @param id identifier used to look up this entry
     * @return the resulting tab position
     */
    static TabPosition after(DockableId id) { return new After(id); }
    /** Places a tab after all existing tabs in the target group. */
    record Append() implements TabPosition { }
    /**
     * Places a tab immediately before the referenced dockable.
     *
     * @param id identifier used to look up this entry
     */
    record Before(DockableId id) implements TabPosition {
        /**
         * Initializes {@code Before} for {@code TabPosition}.
         *
         * @param id identifier used to look up this entry
         */
        public Before { Objects.requireNonNull(id, "id"); }
    }
    /**
     * Places a tab immediately after the referenced dockable.
     *
     * @param id identifier used to look up this entry
     */
    record After(DockableId id) implements TabPosition {
        /**
         * Initializes {@code After} for {@code TabPosition}.
         *
         * @param id identifier used to look up this entry
         */
        public After { Objects.requireNonNull(id, "id"); }
    }
}
