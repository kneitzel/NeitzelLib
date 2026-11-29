package de.neitzel.fx.docking;

import javafx.geometry.Orientation;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Owns the visual split hierarchy and the stable predefined destinations into it. */
final class DockLayoutTree {
    /** A runtime subtree containing either a tab group or a split. */
    private sealed interface Branch permits Leaf, Split {
        /**
         * Resolves the JavaFX node presenting the requested branch.
         *
         * @return the JavaFX node presenting the requested branch
         */
        Node node();
        /**
         * Collects the tab groups in the requested subtree.
         *
         * @return the tab groups in the requested subtree
         */
        List<DockingManager.Group> groups();
        /**
         * Creates a read-only description of the live workspace structure.
         *
         * @return a read-only description of the live workspace structure
         */
        DockLayoutView.LayoutNode view();
    }

    /**
     * A terminal runtime branch backed by a tab group.
     *
     * @param group group referenced by the operation
     */
    private record Leaf(DockingManager.Group group) implements Branch {
        /** {@inheritDoc} */
        @Override public Node node() { return ((DockGroupPane) group.tabs()).surface(); }
        /** {@inheritDoc} */
        @Override public List<DockingManager.Group> groups() { return List.of(group); }
        /** {@inheritDoc} */
        @Override public DockLayoutView.LayoutNode view() {
            Tab selected = group.tabs().getSelectionModel().getSelectedItem();
            return new DockLayoutView.Group(group.id(), group.tabs().getSide(),
                    group.tabs().getTabs().stream().map(tab -> (DockableId) tab.getUserData()).toList(),
                    selected == null ? null : (DockableId) selected.getUserData(),
                    group.tabs() instanceof DockGroupPane pane && pane.isCollapsed(), group.definition().getMode());
        }
    }

    /** A runtime branch dividing the available area between two children. */
    private static final class Split implements Branch {
        /** Child layout branch on this side of the split. */
        private Branch first;
        /** Child layout branch on this side of the split. */
        private Branch second;
        /** JavaFX container responsible for the controls. */
        private final SplitPane pane = new DockSplitPane();
        /** Position at which the target is placed. */
        private double position = .5;
        /** Whether the current pointer gesture has progressed to a drag. */
        private boolean dragging;
        /** Space assigned to a collapsed group's tab rail. */
        private boolean collapsedAllocation;
        /**
         * Initializes {@code Split} for {@code DockLayoutTree}.
         *
         * @param first one of the two ordered children or operands
         * @param second one of the two ordered children or operands
         * @param orientation axis along which the children are split
         */
        Split(Branch first, Branch second, Orientation orientation) {
            this.first = first;
            this.second = second;
            pane.setOrientation(orientation);
        }
        /** {@inheritDoc} */
        @Override public Node node() { return pane; }
        /** {@inheritDoc} */
        @Override public List<DockingManager.Group> groups() {
            var groups = new ArrayList<>(first.groups());
            groups.addAll(second.groups());
            return List.copyOf(groups);
        }
        /** {@inheritDoc} */
        @Override public DockLayoutView.LayoutNode view() {
            return new DockLayoutView.Split(pane.getOrientation(), position, first.view(), second.view());
        }
    }

    /** Owns the root branch installed in a docking area. */
    private static final class Root {
        /** Subtree of the docking layout. */
        private Branch branch;
        /** Placement of the root within the owning pane. */
        private final Consumer<Node> place;
        /**
         * Initializes {@code Root} for {@code DockLayoutTree}.
         *
         * @param branch subtree of the docking layout
         * @param place position of the root in the docking layout
         */
        Root(Branch branch, Consumer<Node> place) { this.branch = branch; this.place = place; }
    }

    /** Listener used to publish or schedule layout geometry changes. */
    private final Runnable geometryChanged;
    /** Policy checked before beginning an interactive resize. */
    private final java.util.function.Predicate<DockGroupId> canResize;

    /**
     * Creates the dock layout tree with listener notified after a geometry update, whether the requested divider change is permitted.
     *
     * @param geometryChanged listener notified after a geometry update
     * @param canResize whether the requested divider change is permitted
     */
    DockLayoutTree(Runnable geometryChanged, java.util.function.Predicate<DockGroupId> canResize) {
        this.geometryChanged = geometryChanged;
        this.canResize = canResize;
    }

    /** Named docking areas associated with root branches. */
    private final Map<DockAreaId, Branch> areas = new LinkedHashMap<>();
    /** Root layout branches owned by this window. */
    private final List<Root> roots = new ArrayList<>();

    /**
     * Attaches a root branch to the named docking area.
     *
     * @param definition declared schema or layout settings used to initialize the target
     * @param place position of the root in the docking layout
     * @param groupFactory creates live tab groups from their definitions
     */
    void addArea(DockLayoutNode definition, Consumer<Node> place,
                 java.util.function.Function<DockGroupDefinition, DockingManager.Group> groupFactory) {
        Branch branch = build(definition, groupFactory);
        roots.add(new Root(branch, place));
        render(branch);
        place.accept(branch.node());
    }

    /**
     * Adds a root reconstructed from persistent layout data.
     *
     * @param state current immutable operation status
     * @param place position of the root in the docking layout
     * @param factory creates a fresh instance when the owner needs it
     */
    void addSnapshot(LayoutSnapshot.Branch state, Consumer<Node> place,
                     java.util.function.Function<LayoutSnapshot.Group, DockingManager.Group> factory) {
        Branch branch = buildSnapshot(state, factory);
        roots.add(new Root(branch, place));
        render(branch);
        place.accept(branch.node());
    }

    /**
     * Reconstructs layout branches from the validated snapshot.
     *
     * @param state current immutable operation status
     * @param factory creates a fresh instance when the owner needs it
     * @return branch reconstructed from the persisted layout node
     */
    private Branch buildSnapshot(LayoutSnapshot.Branch state,
                                 java.util.function.Function<LayoutSnapshot.Group, DockingManager.Group> factory) {
        Branch branch;
        if (state instanceof LayoutSnapshot.Group group) branch = new Leaf(factory.apply(group));
        else {
            LayoutSnapshot.Split stateSplit = (LayoutSnapshot.Split) state;
            Split split = split(buildSnapshot(stateSplit.first(), factory), buildSnapshot(stateSplit.second(), factory),
                    stateSplit.orientation());
            split.position = stateSplit.position();
            branch = split;
        }
        state.aliases().forEach(alias -> areas.put(alias, branch));
        return branch;
    }

    /** Releases the current branches and their surfaces. */
    void clear() {
        detach();
        roots.clear();
        areas.clear();
    }

    /**
     * Replaces the installed layout from a prepared tree.
     *
     * @param candidate proposed state to validate before committing it
     * @param placements operations reinstalling staged root nodes on their hosts
     */
    void installFrom(DockLayoutTree candidate, List<Consumer<Node>> placements) {
        clear();
        areas.putAll(candidate.areas);
        for (int i = 0; i < candidate.roots.size(); i++) {
            roots.add(new Root(candidate.roots.get(i).branch, placements.get(i)));
        }
        render();
    }

    /**
     * Constructs a live layout branch and its UI representation.
     *
     * @param definition declared schema or layout settings used to initialize the target
     * @param groupFactory creates live tab groups from their definitions
     * @return a live layout branch and its UI representation
     */
    private Branch build(DockLayoutNode definition,
                         java.util.function.Function<DockGroupDefinition, DockingManager.Group> groupFactory) {
        DockAreaId id = new DockAreaId(definition.getDestinationId());
        areas.put(id, null);
        Branch branch;
        if (definition instanceof DockGroupDefinition group) {
            branch = new Leaf(groupFactory.apply(group));
        } else {
            DockSplitDefinition splitDefinition = (DockSplitDefinition) definition;
            Split split = split(build(splitDefinition.getFirst(), groupFactory),
                    build(splitDefinition.getSecond(), groupFactory), splitDefinition.getOrientation());
            split.position = splitDefinition.getPosition();
            branch = split;
        }
        areas.put(id, branch);
        return branch;
    }

    /**
     * Collects the tab groups in the requested subtree.
     *
     * @param id identifier used to look up this entry
     * @return the tab groups in the requested subtree
     */
    List<DockingManager.Group> groups(DockAreaId id) {
        Branch branch = areas.get(id);
        return branch == null ? List.of() : branch.groups();
    }

    /**
     * Divides a layout branch to accommodate the incoming group.
     *
     * @param target requested destination for the operation
     * @param added new group introduced by the split
     * @param side edge determining placement or geometry
     */
    void split(DockingManager.Group target, DockingManager.Group added, Side side) {
        Branch old = find(target.id());
        Branch leaf = new Leaf(added);
        Split split = side == Side.LEFT || side == Side.TOP
                ? split(leaf, old, side.isVertical() ? Orientation.HORIZONTAL : Orientation.VERTICAL)
                : split(old, leaf, side.isVertical() ? Orientation.HORIZONTAL : Orientation.VERTICAL);
        detach();
        replace(old, split);
        render();
    }

    /**
     * Divides a layout branch to accommodate the incoming group.
     *
     * @param first one of the two ordered children or operands
     * @param second one of the two ordered children or operands
     * @param orientation axis along which the children are split
     * @return new split branch containing the existing and incoming groups
     */
    private Split split(Branch first, Branch second, Orientation orientation) {
        Split split = new Split(first, second, orientation);
        split.pane.getStyleClass().add("dock-split");
        split.pane.addEventFilter(MouseEvent.ANY, event -> {
            Node divider = divider(event.getPickResult().getIntersectedNode(), split.pane);
            if (divider == null && !split.dragging) return;
            if (divider != null) {
                divider.setCursor(orientation == Orientation.HORIZONTAL ? Cursor.H_RESIZE : Cursor.V_RESIZE);
                if (!divider.getStyleClass().contains("dock-divider")) divider.getStyleClass().add("dock-divider");
            }
            boolean geometryEvent = event.getEventType() == MouseEvent.MOUSE_PRESSED
                    || event.getEventType() == MouseEvent.MOUSE_DRAGGED || event.getEventType() == MouseEvent.MOUSE_RELEASED;
            if (geometryEvent && split.collapsedAllocation) {
                event.consume();
                return;
            }
            if (geometryEvent && split.groups().stream().anyMatch(group -> !canResize.test(group.id()))) {
                if (split.dragging) split.pane.setDividerPositions(split.position);
                split.dragging = false;
                event.consume();
                return;
            }
            if (event.getEventType() == MouseEvent.MOUSE_PRESSED && event.getButton() == MouseButton.PRIMARY) {
                split.dragging = true;
            } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED && split.dragging) {
                split.dragging = false;
                double position = split.pane.getDividers().getFirst().getPosition();
                if (Double.compare(split.position, position) != 0) {
                    split.position = position;
                    geometryChanged.run();
                }
            }
        });
        return split;
    }

    /**
     * Resolves the divider controlling the targeted split.
     *
     * @param node scene-graph node participating in the operation
     * @param pane JavaFX container responsible for the controls
     * @return the divider controlling the targeted split
     */
    private static Node divider(Node node, SplitPane pane) {
        Node divider = null;
        for (Node current = node; current != null; current = current.getParent()) {
            if (current instanceof SplitPane) return current == pane ? divider : null;
            if (current.getStyleClass().contains("split-pane-divider")) divider = current;
        }
        return null;
    }

    /**
     * Tests whether the proposed change touches the geometry of the requested branch.
     *
     * @param id identifier used to look up this entry
     * @param protectedGroup group whose geometry must survive the proposed change
     * @return whether the proposed change touches the geometry of the requested branch
     */
    boolean geometryAffects(DockGroupId id, java.util.function.Predicate<DockingManager.Group> protectedGroup) {
        for (Root root : roots) {
            Branch affected = geometryBranch(root.branch, null, id);
            if (affected != null) return affected.groups().stream().anyMatch(protectedGroup);
        }
        return false;
    }

    /**
     * Finds the branch used for a geometry check.
     *
     * @param branch subtree of the docking layout
     * @param parent enclosing node or owner used for lookup
     * @param id identifier used to look up this entry
     * @return the branch used for a geometry check
     */
    private static Branch geometryBranch(Branch branch, Branch parent, DockGroupId id) {
        if (branch instanceof Leaf leaf) {
            if (!leaf.group.id().equals(id)) return null;
            return parent == null ? leaf : parent;
        }
        Split split = (Split) branch;
        Branch found = geometryBranch(split.first, split, id);
        return found == null ? geometryBranch(split.second, split, id) : found;
    }

    /**
     * Tests whether removing empty branches would touch the specified group.
     *
     * @param source docking group from which a tab moves or which may have become empty
     * @param destination requested destination for the operation
     * @param protectedGroup group whose geometry must survive the proposed change
     * @return whether removing empty branches would touch the specified group
     */
    boolean normalizationAffects(DockGroupId source, DockGroupId destination,
                                 java.util.function.Predicate<DockingManager.Group> protectedGroup) {
        if (find(source).groups().getFirst().tabs().getTabs().size() != 1) return false;
        return roots.stream().anyMatch(root -> normalizationAffects(root.branch, source, destination, protectedGroup));
    }

    /**
     * Tests whether removing empty branches would touch the specified group.
     *
     * @param branch subtree of the docking layout
     * @param source docking group from which a tab moves or which may have become empty
     * @param destination requested destination for the operation
     * @param protectedGroup group whose geometry must survive the proposed change
     * @return whether removing empty branches would touch the specified group
     */
    private static boolean normalizationAffects(Branch branch, DockGroupId source, DockGroupId destination,
                                                java.util.function.Predicate<DockingManager.Group> protectedGroup) {
        if (!(branch instanceof Split split) || find(branch, source) == null) return false;
        if ((emptyAfterMove(split.first, source, destination) || emptyAfterMove(split.second, source, destination))
                && split.groups().stream().anyMatch(protectedGroup)) return true;
        return normalizationAffects(split.first, source, destination, protectedGroup)
                || normalizationAffects(split.second, source, destination, protectedGroup);
    }

    /**
     * Tests whether the move would leave an empty branch.
     *
     * @param branch subtree of the docking layout
     * @param source docking group from which a tab moves or which may have become empty
     * @param destination requested destination for the operation
     * @return whether the move would leave an empty branch
     */
    private static boolean emptyAfterMove(Branch branch, DockGroupId source, DockGroupId destination) {
        return branch.groups().stream().allMatch(group -> group.tabs().getTabs().size()
                - (group.id().equals(source) ? 1 : 0) + (group.id().equals(destination) ? 1 : 0) == 0);
    }

    /**
     * Collapses redundant layout branches after structural changes.
     *
     * @param source docking group from which a tab moves or which may have become empty
     * @return identifiers of groups removed during layout normalization
     */
    List<DockGroupId> normalize(DockGroupId source) {
        return normalize(source, group -> group.tabs().getTabs().isEmpty());
    }

    /**
     * Collapses redundant layout branches after structural changes.
     *
     * @param source docking group from which a tab moves or which may have become empty
     * @param isEmpty predicate identifying branches without resident content
     * @return identifiers of groups removed during layout normalization
     */
    List<DockGroupId> normalize(DockGroupId source, java.util.function.Predicate<DockingManager.Group> isEmpty) {
        Branch emptied = find(source);
        if (emptied == null || !empty(emptied, isEmpty)) return List.of();
        detach();
        List<DockGroupId> removed = new ArrayList<>();
        for (var iterator = roots.iterator(); iterator.hasNext();) {
            Root root = iterator.next();
            boolean affected = includes(root.branch, emptied);
            root.branch = normalize(root.branch, emptied, removed, isEmpty);
            if (affected && root.branch instanceof Leaf leaf && empty(leaf, isEmpty)
                    && !leaf.group.definition().isPersistent()) {
                areas.entrySet().removeIf(entry -> entry.getValue() == leaf);
                removed.add(leaf.group.id());
                iterator.remove();
            }
        }
        render();
        return List.copyOf(removed);
    }

    /**
     * Collapses redundant layout branches after structural changes.
     *
     * @param branch subtree of the docking layout
     * @param emptied branch that lost its last dockable
     * @param removed collects group identifiers eliminated during normalization
     * @param isEmpty predicate identifying branches without resident content
     * @return normalized layout after redundant branches have been removed
     */
    private Branch normalize(Branch branch, Branch emptied, List<DockGroupId> removed,
                             java.util.function.Predicate<DockingManager.Group> isEmpty) {
        if (!(branch instanceof Split split) || !includes(branch, emptied)) return branch;
        split.first = normalize(split.first, emptied, removed, isEmpty);
        split.second = normalize(split.second, emptied, removed, isEmpty);
        boolean firstEmpty = empty(split.first, isEmpty);
        boolean secondEmpty = empty(split.second, isEmpty);
        if (!firstEmpty && !secondEmpty) return split;
        Branch survivor = firstEmpty && !secondEmpty ? split.second : split.first;
        Branch discarded = survivor == split.first ? split.second : split.first;
        discarded.groups().forEach(group -> removed.add(group.id()));
        areas.replaceAll((id, destination) -> destination == split || includes(discarded, destination)
                ? survivor : destination);
        return survivor;
    }

    /**
     * Checks whether the subtree contains the requested group.
     *
     * @param branch subtree of the docking layout
     * @param target requested destination for the operation
     * @return whether the subtree contains the requested group
     */
    private static boolean includes(Branch branch, Branch target) {
        if (branch == target) return true;
        return branch instanceof Split split && (includes(split.first, target) || includes(split.second, target));
    }

    /**
     * Checks whether the subtree has any resident dockables.
     *
     * @param branch subtree of the docking layout
     * @param isEmpty predicate identifying branches without resident content
     * @return whether the subtree has any resident dockables
     */
    private static boolean empty(Branch branch, java.util.function.Predicate<DockingManager.Group> isEmpty) {
        return branch.groups().stream().allMatch(isEmpty);
    }

    /** Reuses the live overlay dimensions when its group starts reserving space again.
     * @param id identifier used to look up this entry
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     */
    void restoreGroupSize(DockGroupId id, double width, double height) {
        for (Root root : roots) {
            restoreGroupSize(nearestSplit(root.branch, id, Orientation.HORIZONTAL), id, width);
            restoreGroupSize(nearestSplit(root.branch, id, Orientation.VERTICAL), id, height);
        }
    }

    /**
     * Finds the nearest enclosing split for a layout branch.
     *
     * @param branch subtree of the docking layout
     * @param id identifier used to look up this entry
     * @param orientation axis along which the children are split
     * @return the nearest enclosing split for a layout branch
     */
    private static Split nearestSplit(Branch branch, DockGroupId id, Orientation orientation) {
        if (!(branch instanceof Split split) || find(branch, id) == null) return null;
        Branch child = find(split.first, id) != null ? split.first : split.second;
        Split nested = nearestSplit(child, id, orientation);
        return nested != null ? nested : split.pane.getOrientation() == orientation ? split : null;
    }

    /**
     * Reinstates the group's saved expanded extent.
     *
     * @param split split branch controlling the group's extent
     * @param id identifier used to look up this entry
     * @param extent length along the group's resize axis
     */
    private static void restoreGroupSize(Split split, DockGroupId id, double extent) {
        if (split == null || extent <= 0) return;
        boolean horizontal = split.pane.getOrientation() == Orientation.HORIZONTAL;
        double span = horizontal ? split.pane.getWidth() : split.pane.getHeight();
        if (span <= 0) return;
        Node divider = split.pane.lookupAll(".split-pane-divider").stream()
                .filter(node -> divider(node, split.pane) == node).findFirst().orElse(null);
        double dividerExtent = divider == null ? 6 : horizontal
                ? divider.getLayoutBounds().getWidth() : divider.getLayoutBounds().getHeight();
        boolean first = find(split.first, id) != null;
        double inset = horizontal ? first ? split.pane.getInsets().getLeft() : split.pane.getInsets().getRight()
                : first ? split.pane.getInsets().getTop() : split.pane.getInsets().getBottom();
        double position = (extent + inset + dividerExtent / 2) / span;
        if (!first) position = 1 - position;
        position = Math.max(0, Math.min(1, position));
        if (Math.abs(position - split.position) * span < 1) return;
        split.position = position;
        if (!split.collapsedAllocation) split.pane.setDividerPositions(position);
    }

    /**
     * Reports whether an interactive divider resize is active.
     *
     * @return whether an interactive divider resize is active
     */
    boolean isResizing() { return roots.stream().anyMatch(root -> isResizing(root.branch)); }
    /**
     * Reports whether an interactive divider resize is active.
     *
     * @param branch subtree of the docking layout
     * @return whether an interactive divider resize is active
     */
    private static boolean isResizing(Branch branch) {
        return branch instanceof Split split && (split.dragging || isResizing(split.first) || isResizing(split.second));
    }

    /**
     * Captures the current root layouts for persistence or transfer.
     *
     * @param edgeAreas mapping of docking areas to their edge placement
     * @return the current root layouts for persistence or transfer
     */
    List<LayoutSnapshot.Root> snapshotRoots(Map<DockAreaId, Side> edgeAreas) {
        return snapshotRoots(edgeAreas, false);
    }

    /**
     * Captures the current root layouts for persistence or transfer.
     *
     * @param edgeAreas mapping of docking areas to their edge placement
     * @param preserveGeometry whether to retain previously captured dimensions
     * @return the current root layouts for persistence or transfer
     */
    List<LayoutSnapshot.Root> snapshotRoots(Map<DockAreaId, Side> edgeAreas, boolean preserveGeometry) {
        return roots.stream().map(root -> {
            Side side = edgeAreas.entrySet().stream().filter(entry -> areas.get(entry.getKey()) == root.branch)
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            LayoutSnapshot.Placement placement = side == null ? LayoutSnapshot.Placement.CENTER
                    : LayoutSnapshot.Placement.valueOf(side.name());
            return new LayoutSnapshot.Root(placement, -1, -1, snapshot(root.branch, preserveGeometry));
        }).toList();
    }

    /**
     * Captures the current state for use independently of later changes.
     *
     * @param branch subtree of the docking layout
     * @param preserveGeometry whether to retain previously captured dimensions
     * @return the current state for use independently of later changes
     */
    private LayoutSnapshot.Branch snapshot(Branch branch, boolean preserveGeometry) {
        List<DockAreaId> aliases = areas.entrySet().stream().filter(entry -> entry.getValue() == branch)
                .map(Map.Entry::getKey).toList();
        if (branch instanceof Split split) {
            return new LayoutSnapshot.Split(aliases, split.pane.getOrientation(), split.position,
                    snapshot(split.first, preserveGeometry), snapshot(split.second, preserveGeometry));
        }
        DockingManager.Group group = ((Leaf) branch).group;
        DockGroupPane tabs = (DockGroupPane) group.tabs();
        Tab selected = tabs.getSelectionModel().getSelectedItem();
        double[] size = tabs.surface().snapshotSize(preserveGeometry);
        return new LayoutSnapshot.Group(aliases, group.id(), new DockAreaId(group.definition().getDestinationId()),
                LayoutSnapshot.GroupSettings.capture(group.definition()), tabs.isCollapsed(),
                size[0], size[1],
                tabs.getTabs().stream().map(tab -> (DockableId) tab.getUserData()).toList(),
                selected == null ? null : (DockableId) selected.getUserData());
    }

    /** Records live group and divider dimensions in the snapshot. */
    void captureGeometry() {
        for (Root root : roots) allocateCollapsed(root.branch);
        for (Root root : roots) captureGeometry(root.branch);
    }

    /**
     * Allocates space for a collapsed tab rail within the split.
     *
     * @param branch subtree of the docking layout
     */
    private static void allocateCollapsed(Branch branch) {
        if (!(branch instanceof Split split)) return;
        boolean firstCollapsed = DockGroupPane.allCollapsed(split.first.node());
        boolean secondCollapsed = DockGroupPane.allCollapsed(split.second.node());
        boolean allocate = firstCollapsed || secondCollapsed;
        SplitPane.setResizableWithParent(split.first.node(), !firstCollapsed);
        SplitPane.setResizableWithParent(split.second.node(), !secondCollapsed);
        if (allocate) {
            split.collapsedAllocation = true;
            split.dragging = false;
            boolean horizontal = split.pane.getOrientation() == Orientation.HORIZONTAL;
            double span = horizontal ? split.pane.getWidth() : split.pane.getHeight();
            double firstExtent = horizontal ? split.first.node().minWidth(-1) : split.first.node().minHeight(-1);
            double secondExtent = horizontal ? split.second.node().minWidth(-1) : split.second.node().minHeight(-1);
            if (span > 0) {
                double position = firstCollapsed && secondCollapsed ? firstExtent / (firstExtent + secondExtent)
                        : firstCollapsed ? (firstExtent + 4) / span : 1 - (secondExtent + 4) / span;
                split.pane.setDividerPositions(Math.max(0, Math.min(1, position)));
            }
        } else if (split.collapsedAllocation) {
            split.collapsedAllocation = false;
            split.pane.setDividerPositions(split.position);
        }
        split.pane.layout();
        for (Node node : split.pane.lookupAll(".split-pane-divider")) {
            if (divider(node, split.pane) == node) node.setVisible(!allocate);
        }
        allocateCollapsed(split.first);
        allocateCollapsed(split.second);
    }

    /**
     * Records live group and divider dimensions in the snapshot.
     *
     * @param branch subtree of the docking layout
     */
    private static void captureGeometry(Branch branch) {
        if (branch instanceof Split split) {
            if (!split.dragging && !split.collapsedAllocation && split.pane.getWidth() > 0 && split.pane.getHeight() > 0
                    && !split.pane.getDividers().isEmpty()) {
                split.position = split.pane.getDividers().getFirst().getPosition();
            }
            captureGeometry(split.first);
            captureGeometry(split.second);
        }
    }

    /**
     * Creates a read-only description of the live workspace structure.
     *
     * @return a read-only description of the live workspace structure
     */
    List<DockLayoutView.Area> view() {
        return areas.entrySet().stream().map(entry -> new DockLayoutView.Area(entry.getKey(),
                entry.getValue().groups().stream().map(group -> (DockLayoutView.Group) new Leaf(group).view()).toList(),
                entry.getValue().view())).toList();
    }

    /**
     * Traverses the layout to locate a matching branch.
     *
     * @param id identifier used to look up this entry
     * @return matching branch when the target belongs to the layout
     */
    private Branch find(DockGroupId id) {
        for (Root root : roots) {
            Branch found = find(root.branch, id);
            if (found != null) return found;
        }
        throw new IllegalArgumentException("Group is not in the layout: " + id);
    }

    /**
     * Traverses the layout to locate a matching branch.
     *
     * @param branch subtree of the docking layout
     * @param id identifier used to look up this entry
     * @return matching branch when the target belongs to the layout
     */
    private static Branch find(Branch branch, DockGroupId id) {
        if (branch instanceof Leaf leaf) return leaf.group.id().equals(id) ? leaf : null;
        Split split = (Split) branch;
        Branch found = find(split.first, id);
        return found == null ? find(split.second, id) : found;
    }

    /**
     * Replaces a branch without changing its siblings.
     *
     * @param old state observed before applying the change
     * @param replacement new state taking the place of the previous value
     */
    private void replace(Branch old, Branch replacement) {
        for (Root root : roots) root.branch = replace(root.branch, old, replacement);
        areas.replaceAll((id, branch) -> branch == old ? replacement : branch);
    }

    /**
     * Replaces a branch without changing its siblings.
     *
     * @param branch subtree of the docking layout
     * @param old state observed before applying the change
     * @param replacement new state taking the place of the previous value
     * @return updated subtree containing the replacement branch
     */
    private static Branch replace(Branch branch, Branch old, Branch replacement) {
        if (branch == old) return replacement;
        if (branch instanceof Split split) {
            split.first = replace(split.first, old, replacement);
            split.second = replace(split.second, old, replacement);
        }
        return branch;
    }

    /** Disconnects a branch from its parent and visible layout. */
    private void detach() {
        for (Root root : roots) {
            root.place.accept(null);
            detach(root.branch);
        }
    }

    /**
     * Disconnects a branch from its parent and visible layout.
     *
     * @param branch subtree of the docking layout
     */
    private static void detach(Branch branch) {
        if (branch instanceof Split split) {
            split.pane.getItems().clear();
            detach(split.first);
            detach(split.second);
        }
    }

    /** Builds the JavaFX presentation for the current branch structure. */
    private void render() {
        for (Root root : roots) {
            render(root.branch);
            root.place.accept(root.branch.node());
        }
    }

    /**
     * Builds the JavaFX presentation for the current branch structure.
     *
     * @param branch subtree of the docking layout
     */
    private static void render(Branch branch) {
        if (branch instanceof Split split) {
            render(split.first);
            render(split.second);
            split.pane.getItems().setAll(split.first.node(), split.second.node());
            split.pane.setDividerPositions(split.position);
        }
    }
}
