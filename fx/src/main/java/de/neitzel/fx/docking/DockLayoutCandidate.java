package de.neitzel.fx.docking;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Detached controls and ID-only placement plans shared by restore and live reset. */
final class DockLayoutCandidate {
    /** Window associated with the operation. */
    final LayoutSnapshot.Window window;
    /** Layout tree owning the relevant branch. */
    final DockLayoutTree tree;
    /** Groups involved in layout or projection. */
    private final Map<DockGroupId, DockingManager.Group> groups = new LinkedHashMap<>();
    /** Tab order staged for each candidate group. */
    private final Map<DockGroupId, List<DockableId>> orders = new LinkedHashMap<>();
    /** Selected tab staged for each candidate group. */
    private final Map<DockGroupId, DockableId> selections = new LinkedHashMap<>();

    /**
     * Creates the dock layout candidate with window associated with the operation, creates a fresh instance when the owner needs it.
     *
     * @param window window associated with the operation
     * @param factory creates a fresh instance when the owner needs it
     * @param geometryChanged listener notified after a geometry update
     * @param canResize whether the requested divider change is permitted
     */
    DockLayoutCandidate(LayoutSnapshot.Window window, Function<LayoutSnapshot.Group, DockingManager.Group> factory,
                        Runnable geometryChanged, Predicate<DockGroupId> canResize) {
        this.window = window;
        tree = new DockLayoutTree(geometryChanged, canResize);
        for (LayoutSnapshot.Root root : window.roots()) {
            tree.addSnapshot(root.branch(), node -> { }, state -> {
                DockingManager.Group group = factory.apply(state);
                groups.put(group.id(), group);
                orders.put(group.id(), new ArrayList<>(state.tabs()));
                selections.put(group.id(), state.selected());
                return group;
            });
        }
    }

    /**
     * Exposes the root branches represented by the candidate workspace layout.
     *
     * @return the root branches represented by the candidate workspace layout
     */
    List<LayoutSnapshot.Root> roots() {
        Map<DockAreaId, javafx.geometry.Side> edges = new LinkedHashMap<>();
        window.roots().stream().filter(root -> root.placement() != LayoutSnapshot.Placement.CENTER)
                .forEach(root -> root.branch().aliases().forEach(alias -> edges.put(alias,
                        javafx.geometry.Side.valueOf(root.placement().name()))));
        return tree.snapshotRoots(edges).stream().map(root -> {
            LayoutSnapshot.Root original = window.roots().stream()
                    .filter(candidate -> candidate.placement() == root.placement()).findFirst().orElseThrow();
            return new LayoutSnapshot.Root(root.placement(), original.preferredWidth(), original.preferredHeight(), root.branch());
        }).toList();
    }

    /** Collapses redundant layout branches after structural changes. */
    void normalize() {
        for (DockGroupId id : List.copyOf(groups.keySet())) {
            if (!orders.containsKey(id) || !orders.get(id).isEmpty()) continue;
            for (DockGroupId removed : tree.normalize(id, group -> orders.get(group.id()).isEmpty())) {
                groups.remove(removed);
                orders.remove(removed);
                selections.remove(removed);
            }
        }
    }

    /**
     * Enumerates the groups in the proposed layout.
     *
     * @return tab groups belonging to the proposed layout
     */
    List<DockingManager.Group> groups() { return List.copyOf(groups.values()); }
    /**
     * Enumerates the groups in the proposed layout.
     *
     * @param area docking region associated with the operation
     * @return tab groups belonging to the proposed layout
     */
    List<DockingManager.Group> groups(DockAreaId area) { return tree.groups(area); }
    /**
     * Lists the candidate group's dockables in tab order.
     *
     * @param group group referenced by the operation
     * @return the candidate group's dockables in tab order
     */
    List<DockableId> tabs(DockGroupId group) { return List.copyOf(orders.get(group)); }
    /**
     * Reads the selected dockable in the candidate group.
     *
     * @param group group referenced by the operation
     * @return the selected dockable in the candidate group
     */
    DockableId selected(DockGroupId group) { return selections.get(group); }
    /**
     * Changes the candidate selection before the layout is committed.
     *
     * @param group group referenced by the operation
     * @param selected current choice or set of choices
     */
    void select(DockGroupId group, DockableId selected) { selections.put(group, selected); }
    /**
     * Removes a dockable from the candidate structure.
     *
     * @param id identifier used to look up this entry
     */
    void remove(DockableId id) {
        orders.values().forEach(order -> order.remove(id));
        selections.replaceAll((group, selected) -> id.equals(selected) ? null : selected);
    }

    /**
     * Installs a modeled placement in the candidate tree.
     *
     * @param id identifier used to look up this entry
     * @param group group referenced by the operation
     * @param index zero-based position within the ordered items
     */
    void place(DockableId id, DockGroupId group, int index) {
        orders.values().forEach(order -> order.remove(id));
        List<DockableId> order = orders.get(group);
        order.add(Math.max(0, Math.min(order.size(), index)), id);
    }
}
