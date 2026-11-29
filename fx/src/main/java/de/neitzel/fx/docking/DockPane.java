package de.neitzel.fx.docking;

import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.geometry.Bounds;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import lombok.Getter;
import lombok.Setter;

/** Embeddable docking area whose definition is captured when a manager attaches. */
public final class DockPane extends Region {
    /**
     * Docking arrangement declared before dynamic moves or restore.
     * @return docking arrangement declared before dynamic moves or restore
     * @param initialLayout docking arrangement declared before dynamic moves or restore
     */
    @Getter @Setter private DockLayout initialLayout = new DockLayout();
    /** JavaFX nodes presenting the current group contents. */
    final BorderPane surface = new BorderPane();
    /** Layer presenting groups above the docked workspace. */
    final DockOverlayLayer overlays = new DockOverlayLayer(this);
    /** Visual marker shown for the current eligible drop destination. */
    private final Rectangle dropIndicator = new Rectangle();
    /** Docking area registered on each outer edge. */
    private final java.util.Map<Side, DockEdgeRegion> edgeAreas = new java.util.EnumMap<>(Side.class);
    /** Manager that owns the target workspace. */
    DockingManager manager;

    /** Creates the dock pane with its initial state. */
    public DockPane() {
        sceneProperty().addListener((observable, previous, current) -> DockStyles.install(current));
        getStyleClass().add("dock-pane");
        getChildren().addAll(surface, overlays);
        dropIndicator.getStyleClass().add("dock-drop-indicator");
        dropIndicator.setManaged(false);
        dropIndicator.setMouseTransparent(true);
        dropIndicator.setVisible(false);
        dropIndicator.setStrokeWidth(2);
        getChildren().add(dropIndicator);
    }

    /**
     * Updates the overlay that marks the current drop destination.
     *
     * @param screenBounds screen-space rectangle for the drop indicator
     * @param noChange whether accepting this drop would preserve the existing arrangement
     */
    void showDropIndicator(Bounds screenBounds, boolean noChange) {
        Bounds local = screenToLocal(screenBounds);
        dropIndicator.setX(local.getMinX());
        dropIndicator.setY(local.getMinY());
        dropIndicator.setWidth(local.getWidth());
        dropIndicator.setHeight(local.getHeight());
        dropIndicator.setFill(noChange ? Color.rgb(100, 100, 100, .15) : Color.rgb(30, 144, 255, .18));
        dropIndicator.setStroke(noChange ? Color.GRAY : Color.DODGERBLUE);
        dropIndicator.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("no-change"), noChange);
        dropIndicator.setVisible(true);
    }

    /** Updates the overlay that marks the current drop destination. */
    void hideDropIndicator() {
        dropIndicator.setVisible(false);
    }

    /**
     * Installs the content assigned to a docking area.
     *
     * @param side edge determining placement or geometry
     * @param content user interface content associated with the dockable
     * @param canResize whether the requested divider change is permitted
     * @param completed callback invoked after the size change is committed
     */
    void setArea(Side side, Node content, java.util.function.BooleanSupplier canResize, Runnable completed) {
        DockEdgeRegion area = edgeAreas.computeIfAbsent(side,
                edge -> new DockEdgeRegion(edge, () -> availableExtent(edge), canResize, completed));
        area.setContent(content);
        switch (side) {
            case LEFT -> surface.setLeft(area);
            case RIGHT -> surface.setRight(area);
            case TOP -> surface.setTop(area);
            case BOTTOM -> surface.setBottom(area);
        }
    }

    /** Removes content from the currently installed areas. */
    void clearAreas() {
        surface.setCenter(null);
        surface.setLeft(null);
        surface.setRight(null);
        surface.setTop(null);
        surface.setBottom(null);
        edgeAreas.clear();
    }

    /**
     * Applies a new extent to an edge area.
     *
     * @param side edge determining placement or geometry
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     */
    void setAreaExtent(Side side, double width, double height) {
        DockEdgeRegion area = edgeAreas.get(side);
        if (area != null) area.updatePreferredExtent(width > 0 ? width : null, height > 0 ? height : null);
    }

    /**
     * Reports whether an interactive divider resize is active.
     *
     * @return whether an interactive divider resize is active
     */
    boolean isResizing() { return edgeAreas.values().stream().anyMatch(DockEdgeRegion::isResizing); }

    /**
     * Reads the last committed extent on the resize axis.
     *
     * @param side edge determining placement or geometry
     * @return the last committed extent on the resize axis
     */
    double committedExtent(Side side) {
        DockEdgeRegion area = edgeAreas.get(side);
        return area == null ? -1 : area.committedExtent();
    }

    /**
     * Determines the edge associated with the supplied layout node.
     *
     * @param node scene-graph node participating in the operation
     * @return the edge associated with the supplied layout node
     */
    Side edgeOf(Node node) {
        for (Node current = node instanceof DockGroupPane group ? group.surface() : node; current != null; current = current.getParent()) {
            if (current instanceof DockEdgeRegion edge) return edge.side();
        }
        return null;
    }

    /**
     * Measures the space available on the requested edge.
     *
     * @param side edge determining placement or geometry
     * @return the space available on the requested edge
     */
    private double availableExtent(Side side) {
        boolean horizontal = side.isVertical();
        double available = horizontal ? getWidth() : getHeight();
        for (var entry : edgeAreas.entrySet()) {
            if (entry.getKey() != side && entry.getKey().isVertical() == horizontal && entry.getValue().isManaged()) {
                available -= horizontal ? entry.getValue().getWidth() : entry.getValue().getHeight();
            }
        }
        Node center = surface.getCenter();
        double remainingMinimum = center == null || !center.isManaged() ? 0
                : horizontal ? center.minWidth(-1) : center.minHeight(-1);
        if (!horizontal) {
            for (Side edge : new Side[]{Side.LEFT, Side.RIGHT}) {
                DockEdgeRegion area = edgeAreas.get(edge);
                if (area != null && area.isManaged()) remainingMinimum = Math.max(remainingMinimum, area.minHeight(-1));
            }
        }
        return available - remainingMinimum;
    }

    /** {@inheritDoc} */
    @Override protected void layoutChildren() {
        surface.resizeRelocate(0, 0, getWidth(), getHeight());
        surface.layout();
        overlays.resizeRelocate(0, 0, getWidth(), getHeight());
        overlays.requestLayout();
        overlays.layout();
    }
    /** {@inheritDoc} */
    @Override protected double computePrefWidth(double height) { return surface.prefWidth(height); }
    /** {@inheritDoc} */
    @Override protected double computePrefHeight(double width) { return surface.prefHeight(width); }
    /** {@inheritDoc} */
    @Override protected double computeMinWidth(double height) { return surface.minWidth(height); }
    /** {@inheritDoc} */
    @Override protected double computeMinHeight(double width) { return surface.minHeight(width); }
}
