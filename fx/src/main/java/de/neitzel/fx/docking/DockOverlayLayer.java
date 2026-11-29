package de.neitzel.fx.docking;

import javafx.geometry.Bounds;
import javafx.geometry.Side;
import javafx.scene.layout.Region;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.event.EventHandler;
import java.util.ArrayList;
import java.util.List;

/** Places live overlay groups above docked content without reserving their expanded size. */
final class DockOverlayLayer extends Region {
    /** Owner providing the parent surface or close operations. */
    private final DockPane host;
    /** Docking controls participating in the current overlay presentation. */
    private final List<DockGroupSurface> anchors = new ArrayList<>();
    /** Event filter detecting input outside the expanded overlay. */
    private final EventHandler<MouseEvent> outsidePress = this::outsidePress;
    /** Scene currently owning the overlay event filters. */
    private Scene registeredScene;
    /** Set after listeners and UI resources have been detached. */
    private boolean disposed;

    /**
     * Creates the dock overlay layer with owner providing the parent surface or close operations.
     *
     * @param host owner providing the parent surface or close operations
     */
    DockOverlayLayer(DockPane host) {
        this.host = host;
        setManaged(false);
        setPickOnBounds(false);
        getStyleClass().add("dock-overlay-layer");
        sceneProperty().addListener((observable, old, current) -> {
            if (registeredScene != null) registeredScene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsidePress);
            registeredScene = disposed ? null : current;
            if (registeredScene != null) registeredScene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsidePress);
        });
    }

    /** Resumes tracking overlay interactions after attachment. */
    void resume() {
        disposed = false;
        if (registeredScene != null) registeredScene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsidePress);
        registeredScene = getScene();
        if (registeredScene != null) registeredScene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsidePress);
    }

    /** Releases overlay event handlers and scene ownership. */
    void dispose() {
        disposed = true;
        if (registeredScene != null) registeredScene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsidePress);
        registeredScene = null;
    }

    /**
     * Dismisses an open group overlay when the press falls outside it.
     *
     * @param event input or lifecycle event delivered to the handler
     */
    private void outsidePress(MouseEvent event) {
        Node target = event.getPickResult().getIntersectedNode();
        if (target == null && event.getTarget() instanceof Node node) target = node;
        if (host.manager != null) host.manager.dismissOutsideOverlays(target);
    }

    /**
     * Updates the overlay layer's connection to its scene.
     *
     * @param anchor reference point used for lookup or placement
     */
    void attach(DockGroupSurface anchor) {
        anchors.add(anchor);
        getChildren().add(anchor.tabs);
        requestLayout();
    }

    /**
     * Updates the overlay layer's connection to its scene.
     *
     * @param anchor reference point used for lookup or placement
     */
    void detach(DockGroupSurface anchor) {
        anchors.remove(anchor);
        getChildren().remove(anchor.tabs);
    }

    /** {@inheritDoc} */
    @Override protected void layoutChildren() {
        for (DockGroupSurface anchor : anchors) {
            DockGroupPane tabs = anchor.tabs;
            Bounds rail = sceneToLocal(anchor.localToScene(anchor.getLayoutBounds()));
            Side edge = host.edgeOf(anchor);
            Side side = edge == null ? tabs.getSide() : edge;
            double width = rail.getWidth();
            double height = rail.getHeight();
            if (!tabs.isCollapsed()) {
                width = Math.max(width, anchor.expandedWidth());
                height = Math.max(height, anchor.expandedHeight());
                double extent = edge == null ? -1 : host.committedExtent(edge);
                if (extent > 0 && anchor.spansEdgeExtent(edge)) {
                    extent = anchor.edgeContentExtent(extent, edge);
                    if (edge.isVertical()) width = extent;
                    else height = extent;
                }
            }
            width = Math.min(getWidth(), width);
            height = Math.min(getHeight(), height);
            double x = side == Side.RIGHT ? rail.getMaxX() - width : rail.getMinX();
            double y = side == Side.BOTTOM ? rail.getMaxY() - height : rail.getMinY();
            tabs.resizeRelocate(Math.max(0, Math.min(getWidth() - width, x)),
                    Math.max(0, Math.min(getHeight() - height, y)), width, height);
            tabs.layout();
        }
    }
}
