package de.neitzel.fx.docking;

import javafx.geometry.Side;
import lombok.Builder;
import lombok.Value;

import java.util.Objects;

/** Immutable partial update: null getters mean unspecified, while false is an explicit value. */
@Value @Builder
public class DockGroupChanges {

    /**
     * Starts a partial update with every setting unspecified.
     *
     * @return a new builder
     */
    public static DockGroupChangesBuilder builder() {
        return new DockGroupChangesBuilder();
    }

    /**
     * Edge on which tab headers appear.
     * @return edge on which tab headers appear
     */
    Side tabSide;
    /**
     * Policy controlling behavior for this request.
     * @return policy controlling behavior for this request
     */
    DockGroupMode mode;
    /**
     * Preferred extent in logical pixels.
     * @return preferred extent in logical pixels
     */
    Double preferredWidth;
    /**
     * Preferred extent in logical pixels.
     * @return preferred extent in logical pixels
     */
    Double preferredHeight;
    /**
     * Bound on the allowed column width in logical pixels.
     * @return bound on the allowed column width in logical pixels
     */
    Double minimumWidth;
    /**
     * Smallest allowed height in logical pixels.
     * @return smallest allowed height in logical pixels
     */
    Double minimumHeight;
    /**
     * Whether the group survives removal of its contents.
     * @return whether the group survives removal of its contents
     */
    Boolean persistent;
    /**
     * Whether a group with no tabs remains visible.
     * @return whether a group with no tabs remains visible
     */
    Boolean visibleWhenEmpty;
    /**
     * Whether empty content relinquishes its layout allocation.
     * @return whether empty content relinquishes its layout allocation
     */
    Boolean releaseSpaceWhenEmpty;
    /**
     * Whether the user can collapse the group.
     * @return whether the user can collapse the group
     */
    Boolean collapsible;
    /**
     * Splits allowed by the group definition.
     * @return splits allowed by the group definition
     */
    SplitDirections splitDirections;

    /** Builder accepts primitive dimensions/flags and requires non-null enum settings. */
    public static class DockGroupChangesBuilder {

        /** Replacement edge for the tab headers. */
        private Side tabSide;

        /** Replacement docking mode. */
        private DockGroupMode mode;

        /** Preferred group width in logical pixels. */
        private Double preferredWidth;

        /** Preferred group height in logical pixels. */
        private Double preferredHeight;

        /** Minimum group width in logical pixels. */
        private Double minimumWidth;

        /** Minimum group height in logical pixels. */
        private Double minimumHeight;

        /** Whether the group persists across layout changes. */
        private Boolean persistent;

        /** Whether a group without tabs remains visible. */
        private Boolean visibleWhenEmpty;

        /** Whether an empty group yields its layout space. */
        private Boolean releaseSpaceWhenEmpty;

        /** Whether the group can be collapsed. */
        private Boolean collapsible;

        /** Directions in which the group may be split. */
        private SplitDirections splitDirections;

        /** Creates a builder with no pending changes. */
        DockGroupChangesBuilder() {}

        /**
         * Captures the specified changes for a docking group.
         *
         * @return changes with null values for unspecified settings
         */
        public DockGroupChanges build() {
            return new DockGroupChanges(tabSide, mode, preferredWidth, preferredHeight,
                    minimumWidth, minimumHeight, persistent, visibleWhenEmpty,
                    releaseSpaceWhenEmpty, collapsible, splitDirections);
        }


        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value docking mode to apply to the group
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder mode(DockGroupMode value) { mode = Objects.requireNonNull(value); return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value edge on which the group displays its tabs
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder tabSide(Side value) { tabSide = Objects.requireNonNull(value); return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value preferred group extent on this axis, in logical pixels
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder preferredWidth(double value) { preferredWidth = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value preferred group extent on this axis, in logical pixels
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder preferredHeight(double value) { preferredHeight = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value minimum group extent on this axis, in logical pixels
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder minimumWidth(double value) { minimumWidth = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value minimum group extent on this axis, in logical pixels
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder minimumHeight(double value) { minimumHeight = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value whether the group persists across layout changes
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder persistent(boolean value) { persistent = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value whether to display the group when it contains no tabs
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder visibleWhenEmpty(boolean value) { visibleWhenEmpty = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value whether an empty group yields its layout space
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder releaseSpaceWhenEmpty(boolean value) { releaseSpaceWhenEmpty = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value whether the group may be collapsed
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder collapsible(boolean value) { collapsible = value; return this; }
        /**
         * Records an explicit replacement for this group setting for the next layout update.
         *
         * @param value directions in which the group may be split
         * @return this change builder for subsequent explicit settings
         */
        public DockGroupChangesBuilder splitDirections(SplitDirections value) { splitDirections = Objects.requireNonNull(value); return this; }
    }

    /**
     * Resolves the effective setting while preserving unspecified group values.
     *
     * @param current state observed before applying the pending change
     * @return the effective setting while preserving unspecified group values
     */
    DockGroupChanges resolved(DockGroupDefinition current) {
        return builder()
                .mode(mode == null ? current.getMode() : mode)
                .tabSide(tabSide == null ? current.getTabSide() : tabSide)
                .preferredWidth(preferredWidth == null ? current.getPreferredWidth() : preferredWidth)
                .preferredHeight(preferredHeight == null ? current.getPreferredHeight() : preferredHeight)
                .minimumWidth(minimumWidth == null ? current.getMinimumWidth() : minimumWidth)
                .minimumHeight(minimumHeight == null ? current.getMinimumHeight() : minimumHeight)
                .persistent(persistent == null ? current.isPersistent() : persistent)
                .visibleWhenEmpty(visibleWhenEmpty == null ? current.isVisibleWhenEmpty() : visibleWhenEmpty)
                .releaseSpaceWhenEmpty(releaseSpaceWhenEmpty == null ? current.isReleaseSpaceWhenEmpty() : releaseSpaceWhenEmpty)
                .collapsible(collapsible == null ? current.isCollapsible() : collapsible)
                .splitDirections(splitDirections == null ? current.getSplitDirections() : splitDirections)
                .build();
    }

    /**
     * Applies the requested setting changes to the supplied group definition.
     *
     * @param target requested destination for the operation
     */
    void applyTo(DockGroupDefinition target) {
        if (mode != null) target.setMode(mode);
        if (tabSide != null) target.setTabSide(tabSide);
        if (preferredWidth != null) target.setPreferredWidth(preferredWidth);
        if (preferredHeight != null) target.setPreferredHeight(preferredHeight);
        if (minimumWidth != null) target.setMinimumWidth(minimumWidth);
        if (minimumHeight != null) target.setMinimumHeight(minimumHeight);
        if (persistent != null) target.setPersistent(persistent);
        if (visibleWhenEmpty != null) target.setVisibleWhenEmpty(visibleWhenEmpty);
        if (releaseSpaceWhenEmpty != null) target.setReleaseSpaceWhenEmpty(releaseSpaceWhenEmpty);
        if (collapsible != null) target.setCollapsible(collapsible);
        if (splitDirections != null) target.setSplitDirections(splitDirections);
    }
}
