package de.neitzel.fx.docking;

import javafx.geometry.Side;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Region;

import java.util.function.DoubleSupplier;
import java.util.function.BooleanSupplier;

/** Retains a side area's extent while its split branch is replaced or hidden. */
final class DockEdgeRegion extends Region {
    /** Constant for divider size used by {@code DockEdgeRegion}. */
    private static final double DIVIDER_SIZE = 5;
    /** Edge determining placement or geometry. */
    private final Side side;
    /** Resize control for changing the group's extent. */
    private final Region divider = new Region();
    /** Upper bound used by the current operation. */
    private final DoubleSupplier maximum;
    /** Callback invoked after the size change is committed. */
    private final Runnable completed;
    /** Policy checked before beginning an interactive resize. */
    private final BooleanSupplier canResize;
    /** User interface content associated with the dockable. */
    private Node content;
    /** Laid-out extent of the edge region. */
    private double extent = -1;
    /** Extent retained after the last completed resize. */
    private double committedExtent = -1;
    /** Pointer or extent sampled at the start of the resize gesture. */
    private double pressedAt;
    /** Pointer or extent sampled at the start of the resize gesture. */
    private double pressedExtent;
    /** Whether the current pointer gesture has progressed to a drag. */
    private boolean dragging;

    /**
     * Creates the dock edge region with edge determining placement or geometry, bound accepted by the target value or dimension.
     *
     * @param side edge determining placement or geometry
     * @param maximum bound accepted by the target value or dimension
     * @param canResize whether the requested divider change is permitted
     * @param completed callback invoked after the size change is committed
     */
    DockEdgeRegion(Side side, DoubleSupplier maximum, BooleanSupplier canResize, Runnable completed) {
        this.side = side;
        this.maximum = maximum;
        this.completed = completed;
        this.canResize = canResize;
        getStyleClass().add("dock-edge-area");
        divider.getStyleClass().add("dock-area-divider");
        divider.setCursor(side.isVertical() ? Cursor.H_RESIZE : Cursor.V_RESIZE);
        divider.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            if (DockGroupPane.allCollapsed(content) || !canResize.getAsBoolean()) {
                event.consume();
                return;
            }
            dragging = true;
            pressedAt = side.isVertical() ? event.getScreenX() : event.getScreenY();
            pressedExtent = Math.max(0, (side.isVertical() ? getWidth() : getHeight()) - DIVIDER_SIZE);
            event.consume();
        });
        divider.setOnMouseDragged(event -> {
            if (!dragging || content == null) return;
            if (!canResize.getAsBoolean()) {
                cancelResize();
                event.consume();
                return;
            }
            double current = side.isVertical() ? event.getScreenX() : event.getScreenY();
            double direction = side == Side.LEFT || side == Side.TOP ? 1 : -1;
            double minimum = side.isVertical() ? content.minWidth(-1) : content.minHeight(-1);
            extent = Math.max(minimum, Math.min(maximum.getAsDouble() - DIVIDER_SIZE,
                    pressedExtent + direction * (current - pressedAt)));
            requestLayout();
            event.consume();
        });
        divider.setOnMouseReleased(event -> {
            if (!dragging) return;
            if (!canResize.getAsBoolean()) {
                cancelResize();
                event.consume();
                return;
            }
            dragging = false;
            if (Double.compare(committedExtent, extent) != 0) {
                committedExtent = extent;
                completed.run();
            }
            event.consume();
        });
    }

    /** Discards an in-progress edge resize. */
    private void cancelResize() {
        dragging = false;
        extent = committedExtent;
        requestLayout();
    }

    /**
     * Updates user interface content associated with the dockable.
     *
     * @param content user interface content associated with the dockable
     */
    void setContent(Node content) {
        managedProperty().unbind();
        visibleProperty().unbind();
        this.content = content;
        getChildren().clear();
        if (content == null) {
            setManaged(false);
            setVisible(false);
            return;
        }
        getChildren().addAll(content, divider);
        managedProperty().bind(content.managedProperty());
        visibleProperty().bind(content.visibleProperty());
        requestLayout();
    }

    /**
     * Tests whether an edge resize would change the stored extent.
     *
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     * @return whether an edge resize would change the stored extent
     */
    boolean changesPreferredExtent(Double width, Double height) {
        Double requested = side.isVertical() ? width : height;
        return requested != null && Double.compare(requested, committedExtent) != 0;
    }

    /**
     * Stores the new preferred size along the edge's resize axis.
     *
     * @param width extent in logical pixels
     * @param height extent in logical pixels
     */
    void updatePreferredExtent(Double width, Double height) {
        Double requested = side.isVertical() ? width : height;
        if (requested == null) return;
        extent = requested;
        committedExtent = requested;
        requestLayout();
    }

    /**
     * Reads the last committed extent on the resize axis.
     *
     * @return the last committed extent on the resize axis
     */
    double committedExtent() { initializeExtent(); return committedExtent; }

    /** Sets the initial edge size before interactive resizing begins. */
    private void initializeExtent() {
        if (extent >= 0 || content == null) return;
        extent = expandedPreference(content, side.isVertical());
        committedExtent = extent;
    }

    /**
     * Reads the preferred extent to restore when expanded.
     *
     * @param node scene-graph node participating in the operation
     * @param width extent in logical pixels
     * @return the preferred extent to restore when expanded
     */
    private static double expandedPreference(Node node, boolean width) {
        if (node instanceof DockGroupSurface anchor) return width ? anchor.expandedWidth() : anchor.expandedHeight();
        if (!(node instanceof javafx.scene.control.SplitPane split)) return width ? node.prefWidth(-1) : node.prefHeight(-1);
        boolean parallel = (split.getOrientation() == javafx.geometry.Orientation.HORIZONTAL) == width;
        var extents = split.getItems().stream().mapToDouble(child -> expandedPreference(child, width));
        double extent = parallel ? extents.sum() : extents.max().orElse(0);
        if (parallel) {
            for (Node divider : split.lookupAll(".split-pane-divider")) {
                Node owner = divider.getParent();
                while (owner != null && !(owner instanceof javafx.scene.control.SplitPane)) owner = owner.getParent();
                if (owner == split) extent += width ? divider.prefWidth(-1) : divider.prefHeight(-1);
            }
        }
        return extent + (width ? split.getInsets().getLeft() + split.getInsets().getRight()
                : split.getInsets().getTop() + split.getInsets().getBottom());
    }
    /**
     * Exposes edge determining placement or geometry.
     *
     * @return edge determining placement or geometry
     */
    Side side() { return side; }
    /**
     * Reports whether an interactive divider resize is active.
     *
     * @return whether an interactive divider resize is active
     */
    boolean isResizing() { return dragging; }

    /** {@inheritDoc} */
    @Override protected double computePrefWidth(double height) {
        return side.isVertical() ? displayedExtent() + dividerSize() : content == null ? 0 : content.prefWidth(height);
    }

    /** {@inheritDoc} */
    @Override protected double computePrefHeight(double width) {
        return side.isHorizontal() ? displayedExtent() + dividerSize() : content == null ? 0 : content.prefHeight(width);
    }

    /** {@inheritDoc} */
    @Override protected double computeMinWidth(double height) {
        return content == null ? 0 : content.minWidth(height) + (side.isVertical() ? dividerSize() : 0);
    }

    /** {@inheritDoc} */
    @Override protected double computeMinHeight(double width) {
        return content == null ? 0 : content.minHeight(width) + (side.isHorizontal() ? dividerSize() : 0);
    }

    /**
     * Measures the divider along the resize axis.
     *
     * @return the divider along the resize axis
     */
    private double dividerSize() { return DockGroupPane.allCollapsed(content) ? 0 : DIVIDER_SIZE; }

    /**
     * Measures the currently laid out extent of the edge region.
     *
     * @return the currently laid out extent of the edge region
     */
    private double displayedExtent() {
        initializeExtent();
        return DockGroupPane.allCollapsed(content)
                ? side.isVertical() ? content.prefWidth(-1) : content.prefHeight(-1) : extent;
    }

    /** {@inheritDoc} */
    @Override protected void layoutChildren() {
        if (content == null) return;
        double dividerSize = dividerSize();
        divider.setVisible(dividerSize > 0);
        double width = getWidth();
        double height = getHeight();
        if (side.isVertical()) {
            content.resizeRelocate(side == Side.RIGHT ? dividerSize : 0, 0,
                    Math.max(0, width - dividerSize), height);
            divider.resizeRelocate(side == Side.RIGHT ? 0 : width - dividerSize, 0, dividerSize, height);
        } else {
            content.resizeRelocate(0, side == Side.BOTTOM ? dividerSize : 0,
                    width, Math.max(0, height - dividerSize));
            divider.resizeRelocate(0, side == Side.BOTTOM ? 0 : height - dividerSize, width, dividerSize);
        }
    }
}
