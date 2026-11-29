package de.neitzel.fx.docking;

import javafx.scene.Node;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.Tab;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Region;

/** Keeps the same tab headers and live content while exposing only the header rail. */
final class DockGroupPane extends TabPane {
    /** Declared schema or layout settings used to initialize the target. */
    private final DockGroupDefinition definition;
    /** Whether the group is collapsed to its tab rail. */
    private boolean collapsed;
    /** JavaFX nodes presenting the current group contents. */
    private final DockGroupSurface surface;

    /**
     * Creates the dock group pane with declared schema or layout settings used to initialize the target.
     *
     * @param definition declared schema or layout settings used to initialize the target
     */
    DockGroupPane(DockGroupDefinition definition) {
        this.definition = definition;
        surface = new DockGroupSurface(this, definition);
        getStyleClass().add("dock-group");
    }

    /**
     * Exposes javaFX nodes presenting the current group contents.
     *
     * @return javaFX nodes presenting the current group contents
     */
    DockGroupSurface surface() { return surface; }
    /**
     * Measures the collapsed tab rail for layout.
     *
     * @return the collapsed tab rail for layout
     */
    double railWidth() { return getSide().isVertical() ? headerExtent() : headerLength(); }
    /**
     * Measures the collapsed tab rail for layout.
     *
     * @return the collapsed tab rail for layout
     */
    double railHeight() { return getSide().isHorizontal() ? headerExtent() : headerLength(); }
    /**
     * Reports whether the group currently uses overlay mode.
     *
     * @return whether the group currently uses overlay mode
     */
    boolean isOverlay() { return definition.getMode() == DockGroupMode.OVERLAY; }
    /**
     * Reports whether only the group's collapsed presentation is visible.
     *
     * @return whether only the group's collapsed presentation is visible
     */
    boolean isCollapsed() { return collapsed; }
    /**
     * Reports column or tab header targeted by the interaction.
     *
     * @param node scene-graph node participating in the operation
     * @return {@code true} when {@code headerTab(node) != null} evaluates to true
     */
    boolean isHeader(Node node) { return headerTab(node) != null; }

    /**
     * Updates whether the group is collapsed to its tab rail.
     *
     * @param collapsed whether the group is collapsed to its tab rail
     */
    void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("collapsed"), collapsed);
        requestLayout();
    }

    /**
     * Attaches keyboard and pointer actions to the tab headers.
     *
     * @param activate callback activating the dockable of a selected header
     * @param collapse action collapsing the group from its header
     */
    void installHeaderActions(java.util.function.Consumer<Tab> activate, Runnable collapse) {
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE && !collapsed && definition.isCollapsible()) {
                collapse.run();
                event.consume();
            }
        });
        Tab[] pressed = {null};
        boolean[] selected = {false};
        boolean[] wasCollapsed = {false};
        addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            pressed[0] = headerTab(event.getPickResult().getIntersectedNode());
            selected[0] = pressed[0] != null && getSelectionModel().getSelectedItem() == pressed[0];
            wasCollapsed[0] = collapsed;
        });
        addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
            if (event.getButton() != MouseButton.PRIMARY || !event.isStillSincePress()) return;
            Tab clicked = headerTab(event.getPickResult().getIntersectedNode());
            if (clicked == null || clicked != pressed[0]) return;
            pressed[0] = null;
            if (wasCollapsed[0]) activate.accept(clicked);
            else if (selected[0] && definition.isCollapsible()) collapse.run();
        });
    }

    /**
     * Finds the tab represented by the supplied header node.
     *
     * @param target requested destination for the operation
     * @return the tab represented by the supplied header node
     */
    private Tab headerTab(Node target) {
        for (Node current = target; current != null && current != this; current = current.getParent()) {
            if (current.getStyleClass().contains("tab-close-button")) return null;
            if (current instanceof TabPane) return null;
            for (Tab tab : getTabs()) {
                if (tab.getId() != null && tab.getId().equals(current.getId())) return tab;
            }
        }
        return null;
    }

    /** Moves keyboard focus to the selected tab's header. */
    void focusSelectedHeader() {
        Tab selected = getSelectionModel().getSelectedItem();
        Node strip = ownedSkinChild("tab-header-area");
        Node header = selected == null || strip == null ? null : strip.lookup("#" + selected.getId());
        if (header != null) {
            header.setFocusTraversable(true);
            header.requestFocus();
        }
    }

    /**
     * Tests whether all groups in the subtree are collapsed.
     *
     * @param node scene-graph node participating in the operation
     * @return whether all groups in the subtree are collapsed
     */
    static boolean allCollapsed(Node node) {
        if (node instanceof DockGroupSurface surface) return surface.unreserved();
        if (node instanceof DockGroupPane group) return group.isCollapsed() || group.isOverlay();
        return node instanceof SplitPane split && !split.getItems().isEmpty()
                && split.getItems().stream().allMatch(DockGroupPane::allCollapsed);
    }

    /**
     * Measures the tab header strip for group layout.
     *
     * @return the tab header strip for group layout
     */
    private double headerExtent() {
        Node header = ownedSkinChild("tab-header-area");
        return header instanceof Region region ? Math.max(24, region.prefHeight(-1)) : 28;
    }

    /**
     * Measures the tab header strip for group layout.
     *
     * @return the tab header strip for group layout
     */
    private double headerLength() {
        Node header = ownedSkinChild("tab-header-area");
        return header instanceof Region region ? Math.max(24, region.prefWidth(-1)) : Math.max(24, getTabs().size() * 32);
    }

    /** {@inheritDoc} */
    @Override protected double computePrefWidth(double height) {
        return collapsed ? getSide().isVertical() ? headerExtent() : headerLength() : definition.getPreferredWidth();
    }
    /** {@inheritDoc} */
    @Override protected double computePrefHeight(double width) {
        return collapsed ? getSide().isHorizontal() ? headerExtent() : headerLength() : definition.getPreferredHeight();
    }
    /** {@inheritDoc} */
    @Override protected double computeMinWidth(double height) {
        return collapsed ? getSide().isVertical() ? headerExtent() : headerLength() : definition.getMinimumWidth();
    }
    /** {@inheritDoc} */
    @Override protected double computeMinHeight(double width) {
        return collapsed ? getSide().isHorizontal() ? headerExtent() : headerLength() : definition.getMinimumHeight();
    }
    /**
     * Locates a control skin node belonging to this tab group.
     *
     * @param styleClass CSS class identifying the desired skin node
     * @return a control skin node belonging to this tab group
     */
    private Node ownedSkinChild(String styleClass) {
        return getChildrenUnmodifiable().stream().filter(node -> node.getStyleClass().contains(styleClass))
                .findFirst().orElse(null);
    }

    /**
     * Tests whether the node lies inside the selected tab's content.
     *
     * @param wrapper skin wrapper whose descendants may contain the selected content
     * @param selectedContent scene-graph node belonging to the selected tab
     * @return whether the node lies inside the selected tab's content
     */
    private boolean containsSelectedContent(Node wrapper, Node selectedContent) {
        for (Node current = selectedContent; current != null && current != this; current = current.getParent()) {
            if (current == wrapper) return true;
        }
        return false;
    }

    /** {@inheritDoc} */
    @Override protected void layoutChildren() {
        super.layoutChildren();
        Node strip = ownedSkinChild("tab-header-area");
        if (strip != null) {
            for (Tab tab : getTabs()) DockTabPresentation.updateHeader(tab, strip.lookup("#" + tab.getId()));
        }
        Tab selected = getSelectionModel().getSelectedItem();
        Node selectedContent = selected == null ? null : selected.getContent();
        for (Node wrapper : getChildrenUnmodifiable()) {
            if (wrapper.getStyleClass().contains("tab-content-area")) {
                wrapper.setVisible(!collapsed && containsSelectedContent(wrapper, selectedContent));
            }
        }
    }
}
