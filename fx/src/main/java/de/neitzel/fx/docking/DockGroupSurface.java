package de.neitzel.fx.docking;

import javafx.scene.Node;
import javafx.scene.layout.Region;

/** Stable layout anchor; an overlay's live TabPane is hosted above the docked surface. */
final class DockGroupSurface extends Region {
    /** Tabs participating in this layout operation. */
    final DockGroupPane tabs;
    /** Declared schema or layout settings used to initialize the target. */
    private final DockGroupDefinition definition;
    /** Owner providing the parent surface or close operations. */
    private DockPane host;
    /** Last expanded extent used when reopening the group. */
    private double expandedWidth;
    /** Last expanded extent used when reopening the group. */
    private double expandedHeight;
    /** Group dimension retained after an explicit resize. */
    private double committedWidth;
    /** Group dimension retained after an explicit resize. */
    private double committedHeight;

    /**
     * Creates the dock group surface with tabs participating in this layout operation, declared schema or layout settings used to initialize the target.
     *
     * @param tabs tabs participating in this layout operation
     * @param definition declared schema or layout settings used to initialize the target
     */
    DockGroupSurface(DockGroupPane tabs, DockGroupDefinition definition) {
        this.tabs = tabs;
        this.definition = definition;
        getStyleClass().add("dock-group-surface");
        getChildren().add(tabs);
        visibleProperty().bind(tabs.visibleProperty());
        managedProperty().bind(tabs.managedProperty());
        parentProperty().addListener((observable, old, current) -> { if (current == null) detach(); });
    }

    /**
     * Determines whether the group leaves its layout space available to siblings.
     *
     * @return whether the group leaves its layout space available to siblings
     */
    boolean unreserved() { return tabs.isCollapsed() || tabs.isOverlay(); }
    /**
     * Measures the group's size when laid out in its expanded presentation.
     *
     * @return the group's size when laid out in its expanded presentation
     */
    double expandedWidth() { return expandedWidth > 0 ? expandedWidth : definition.getPreferredWidth(); }
    /**
     * Measures the group's size when laid out in its expanded presentation.
     *
     * @return the group's size when laid out in its expanded presentation
     */
    double expandedHeight() { return expandedHeight > 0 ? expandedHeight : definition.getPreferredHeight(); }

    /**
     * Captures the extent needed to reconstruct the group at restore time.
     *
     * @param preserveGeometry whether to retain previously captured dimensions
     * @return the extent needed to reconstruct the group at restore time
     */
    double[] snapshotSize(boolean preserveGeometry) {
        if (!preserveGeometry || committedWidth <= 0 || committedHeight <= 0) {
            committedWidth = expandedWidth();
            committedHeight = expandedHeight();
        }
        return new double[]{committedWidth, committedHeight};
    }

    /**
     * Tests whether this surface spans the measured edge.
     *
     * @param side edge determining placement or geometry
     * @return whether this surface spans the measured edge
     */
    boolean spansEdgeExtent(javafx.geometry.Side side) {
        for (Node current = getParent(); current != null && !(current instanceof DockEdgeRegion); current = current.getParent()) {
            if (current instanceof javafx.scene.control.SplitPane split
                    && (split.getOrientation() == javafx.geometry.Orientation.HORIZONTAL) == side.isVertical()) return false;
        }
        return true;
    }

    /**
     * Measures the space occupied by the edge content.
     *
     * @param extent length along the group's resize axis
     * @param side edge determining placement or geometry
     * @return the space occupied by the edge content
     */
    double edgeContentExtent(double extent, javafx.geometry.Side side) {
        for (Node current = getParent(); current != null && !(current instanceof DockEdgeRegion); current = current.getParent()) {
            if (current instanceof javafx.scene.control.SplitPane split) {
                extent -= side.isVertical() ? split.getInsets().getLeft() + split.getInsets().getRight()
                        : split.getInsets().getTop() + split.getInsets().getBottom();
            }
        }
        return Math.max(0, extent);
    }

    /**
     * Tests whether relayout would alter the group's preferred dimensions.
     *
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     * @return whether relayout would alter the group's preferred dimensions
     */
    boolean changesPreferredSize(Double width, Double height) {
        return tabs.isOverlay() && ((width != null && Double.compare(width, expandedWidth()) != 0)
                || (height != null && Double.compare(height, expandedHeight()) != 0));
    }

    /**
     * Remembers the new preferred dimensions after layout.
     *
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     */
    void updatePreferredSize(Double width, Double height) {
        if (width != null) expandedWidth = width;
        if (height != null) expandedHeight = height;
    }

    /** Applies the live group's settings to the visible control. */
    void synchronize() {
        DockPane target = null;
        for (Node current = getParent(); current != null; current = current.getParent()) {
            if (current instanceof DockPane pane) { target = pane; break; }
        }
        if (host != null && (host != target || !tabs.isOverlay())) detach();
        if (tabs.isOverlay() && target != null && host == null) {
            getChildren().remove(tabs);
            host = target;
            host.overlays.attach(this);
        }
        requestLayout();
        if (target != null) target.requestLayout();
    }

    /** Disconnects listeners and controls from the group surface. */
    private void detach() {
        if (host == null) return;
        host.overlays.detach(this);
        host = null;
        getChildren().add(tabs);
    }

    /** {@inheritDoc} */
    @Override protected double computePrefWidth(double height) {
        return tabs.isOverlay() ? tabs.railWidth() : tabs.prefWidth(height);
    }
    /** {@inheritDoc} */
    @Override protected double computePrefHeight(double width) {
        return tabs.isOverlay() ? tabs.railHeight() : tabs.prefHeight(width);
    }
    /** {@inheritDoc} */
    @Override protected double computeMinWidth(double height) {
        return tabs.isOverlay() ? tabs.railWidth() : tabs.minWidth(height);
    }
    /** {@inheritDoc} */
    @Override protected double computeMinHeight(double width) {
        return tabs.isOverlay() ? tabs.railHeight() : tabs.minHeight(width);
    }
    /** {@inheritDoc} */
    @Override protected void layoutChildren() {
        if (host == null) {
            tabs.resizeRelocate(0, 0, getWidth(), getHeight());
            if (!tabs.isCollapsed() && !tabs.isOverlay()) {
                expandedWidth = getWidth();
                expandedHeight = getHeight();
            }
        } else host.overlays.requestLayout();
    }
}
