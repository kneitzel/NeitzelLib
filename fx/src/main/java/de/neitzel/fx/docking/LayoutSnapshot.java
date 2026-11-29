package de.neitzel.fx.docking;

import javafx.geometry.Orientation;
import javafx.geometry.Rectangle2D;
import javafx.geometry.Side;
import java.util.List;
import java.util.Map;

/** Versioned immutable layout data; document contents and JavaFX Nodes remain application-owned.
 * @param version format or schema version used to interpret the data
 * @param windows windows observed during this inventory
 * @param activeDockableId dockable identifier selected for activation
 * @param returnPositions remembered main-window insertion points for detached contents
 * @param initialIntents placements declared before dynamic workspace changes
 */
public record LayoutSnapshot(int version, List<Window> windows, DockableId activeDockableId,
                             Map<DockableId, ReturnPosition> returnPositions,
                             Map<DockableId, DockAreaId> initialIntents) {
    /** Newest supported persisted format revision. */
    public static final int CURRENT_VERSION = 1;
    /**
     * Creates the layout snapshot with format or schema version used to interpret the data, windows observed during this inventory.
     *
     * @param version format or schema version used to interpret the data
     * @param windows windows observed during this inventory
     * @param activeDockableId dockable identifier selected for activation
     * @param returnPositions remembered main-window insertion points for detached contents
     * @param initialIntents placements declared before dynamic workspace changes
     */
    public LayoutSnapshot {
        windows = List.copyOf(windows);
        returnPositions = Map.copyOf(returnPositions);
        initialIntents = Map.copyOf(initialIntents);
    }

    /**
     * Resolves saved group aliases against the identifiers of the restored layout.
     *
     * @param window window associated with the operation
     * @param remap mapping from saved group identities to their replacements
     * @return saved group aliases against the identifiers of the restored layout
     */
    static Window remapGroups(Window window, java.util.function.Function<DockGroupId, DockGroupId> remap) {
        return new Window(window.id(), window.main(), window.bounds(), window.roots().stream()
                .map(root -> new Root(root.placement(), root.preferredWidth(), root.preferredHeight(),
                        remapGroups(root.branch(), remap))).toList());
    }

    /**
     * Resolves saved group aliases against the identifiers of the restored layout.
     *
     * @param branch subtree of the docking layout
     * @param remap mapping from saved group identities to their replacements
     * @return saved group aliases against the identifiers of the restored layout
     */
    private static Branch remapGroups(Branch branch, java.util.function.Function<DockGroupId, DockGroupId> remap) {
        if (branch instanceof Split split) return new Split(split.aliases(), split.orientation(), split.position(),
                remapGroups(split.first(), remap), remapGroups(split.second(), remap));
        Group group = (Group) branch;
        return new Group(group.aliases(), remap.apply(group.id()), group.originArea(), group.settings(),
                group.collapsed(), group.expandedWidth(), group.expandedHeight(), group.tabs(), group.selected());
    }

    /** Identifies the placement of a persisted root in a docking window. */
    public enum Placement {
        /** Places the root at this position in the window layout. */
        CENTER,
        /** Places the root at this position in the window layout. */
        LEFT,
        /** Places the root at this position in the window layout. */
        RIGHT,
        /** Places the root at this position in the window layout. */
        TOP,
        /** Places the root at this position in the window layout. */
        BOTTOM }
    /**
     * Captures one main or floating window and its layout roots.
     *
     * @param id identifier used to look up this entry
     * @param main primary workspace window
     * @param bounds rectangle in logical screen coordinates
     * @param roots root layout entries belonging to the window
     */
    public record Window(DockWindowId id, boolean main, Rectangle2D bounds, List<Root> roots) {
        /**
         * Initializes {@code Window} for {@code LayoutSnapshot}.
         *
         * @param id identifier used to look up this entry
         * @param main primary workspace window
         * @param bounds rectangle in logical screen coordinates
         * @param roots root layout entries belonging to the window
         */
        public Window { roots = List.copyOf(roots); }
    }
    /**
     * Persists a docking area's root branch and preferred extents.
     *
     * @param placement destination within the layout
     * @param preferredWidth preferred extent in logical pixels
     * @param preferredHeight preferred extent in logical pixels
     * @param branch subtree of the docking layout
     */
    public record Root(Placement placement, double preferredWidth, double preferredHeight, Branch branch) { }
    /** Persistent representation of a split or terminal group. */
    public sealed interface Branch {
        /**
         * Collects the saved identifiers accepted for a layout branch.
         *
         * @return the saved identifiers accepted for a layout branch
         */
        List<DockAreaId> aliases();
    }
    /**
     * Stores the orientation, division point and children of a split.
     *
     * @param aliases additional identifiers resolving to this layout branch
     * @param orientation axis along which the children are split
     * @param position position at which the target is placed
     * @param first one of the two ordered children or operands
     * @param second one of the two ordered children or operands
     */
    public record Split(List<DockAreaId> aliases, Orientation orientation, double position,
                        Branch first, Branch second) implements Branch {
        /**
         * Initializes {@code Split} for {@code LayoutSnapshot}.
         *
         * @param aliases additional identifiers resolving to this layout branch
         * @param orientation axis along which the children are split
         * @param position position at which the target is placed
         * @param first one of the two ordered children or operands
         * @param second one of the two ordered children or operands
         */
        public Split { aliases = List.copyOf(aliases); }
    }
    /**
     * Stores the group's identifiers, settings, tab order, selection and dimensions.
     *
     * @param aliases additional identifiers resolving to this layout branch
     * @param id identifier used to look up this entry
     * @param originArea docking area in which the group originated
     * @param settings options retained for the group or view
     * @param collapsed whether the group is collapsed to its tab rail
     * @param expandedWidth last expanded extent used when reopening the group
     * @param expandedHeight last expanded extent used when reopening the group
     * @param tabs tabs participating in this layout operation
     * @param selected current choice or set of choices
     */
    public record Group(List<DockAreaId> aliases, DockGroupId id, DockAreaId originArea,
                        GroupSettings settings, boolean collapsed, double expandedWidth, double expandedHeight,
                        List<DockableId> tabs, DockableId selected) implements Branch {
        /**
         * Initializes {@code Group} for {@code LayoutSnapshot}.
         *
         * @param aliases additional identifiers resolving to this layout branch
         * @param id identifier used to look up this entry
         * @param originArea docking area in which the group originated
         * @param settings options retained for the group or view
         * @param collapsed whether the group is collapsed to its tab rail
         * @param expandedWidth last expanded extent used when reopening the group
         * @param expandedHeight last expanded extent used when reopening the group
         * @param tabs tabs participating in this layout operation
         * @param selected current choice or set of choices
         */
        public Group { aliases = List.copyOf(aliases); tabs = List.copyOf(tabs); }
    }
    /**
     * Restores the remembered destination of a detached dockable.
     *
     * @param target requested destination for the operation
     * @param areaId stable identifier of the docking area
     */
    public record ReturnPosition(DockTarget target, DockAreaId areaId) { }
    /**
     * Serializes the geometry, visibility and placement policies for a tab group.
     *
     * @param tabSide edge on which tab headers appear
     * @param mode policy controlling behavior for this request
     * @param preferredWidth preferred extent in logical pixels
     * @param preferredHeight preferred extent in logical pixels
     * @param minimumWidth bound on the allowed column width in logical pixels
     * @param minimumHeight smallest allowed height in logical pixels
     * @param persistent whether the group survives removal of its contents
     * @param visibleWhenEmpty whether a group with no tabs remains visible
     * @param releaseSpaceWhenEmpty whether empty content relinquishes its layout allocation
     * @param collapsible whether the user can collapse the group
     * @param splitDirections splits allowed by the group definition
     */
    public record GroupSettings(Side tabSide, DockGroupMode mode, double preferredWidth, double preferredHeight,
                                double minimumWidth, double minimumHeight, boolean persistent,
                                boolean visibleWhenEmpty, boolean releaseSpaceWhenEmpty, boolean collapsible,
                                SplitDirections splitDirections) {
        /**
         * Captures the workspace definitions needed to rebuild it later.
         *
         * @param definition declared schema or layout settings used to initialize the target
         * @return the workspace definitions needed to rebuild it later
         */
        static GroupSettings capture(DockGroupDefinition definition) {
            return new GroupSettings(definition.getTabSide(), definition.getMode(), definition.getPreferredWidth(),
                    definition.getPreferredHeight(), definition.getMinimumWidth(), definition.getMinimumHeight(),
                    definition.isPersistent(), definition.isVisibleWhenEmpty(), definition.isReleaseSpaceWhenEmpty(),
                    definition.isCollapsible(), definition.getSplitDirections());
        }

        /**
         * Reconstructs the group definition from its saved settings.
         *
         * @param origin area used to reconstruct this saved group's definition
         * @return live group definition reconstructed from stored group settings
         */
        DockGroupDefinition definition(DockAreaId origin) {
            DockGroupDefinition definition = new DockGroupDefinition(origin.value());
            DockGroupChanges.builder().tabSide(tabSide).mode(mode).preferredWidth(preferredWidth)
                    .preferredHeight(preferredHeight).minimumWidth(minimumWidth).minimumHeight(minimumHeight)
                    .persistent(persistent).visibleWhenEmpty(visibleWhenEmpty).releaseSpaceWhenEmpty(releaseSpaceWhenEmpty)
                    .collapsible(collapsible).splitDirections(splitDirections).build().applyTo(definition);
            return definition;
        }
    }
}
