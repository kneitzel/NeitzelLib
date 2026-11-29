package de.neitzel.fx.docking;

import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** Fits requested floating frames to the visible part of an available screen. */
final class DockWindowBounds {
    /** Initializes the dock window bounds. */
    private DockWindowBounds() { }

    /**
     * Chooses initial bounds for a newly detached window.
     *
     * @param main primary workspace window
     * @return initial bounds for a newly detached window
     */
    static Rectangle2D defaults(Stage main) {
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double x = Double.isFinite(main.getX()) ? main.getX() + 40 : screen.getMinX() + 40;
        double y = Double.isFinite(main.getY()) ? main.getY() + 40 : screen.getMinY() + 40;
        return new Rectangle2D(x, y, 600, 400);
    }

    /**
     * Checks that the stored rectangle can represent a window on screen.
     *
     * @param bounds rectangle in logical screen coordinates
     * @return whether all coordinates are usable and dimensions are positive
     */
    static boolean valid(Rectangle2D bounds) {
        return Double.isFinite(bounds.getMinX()) && Double.isFinite(bounds.getMinY())
                && Double.isFinite(bounds.getWidth()) && Double.isFinite(bounds.getHeight())
                && bounds.getWidth() > 0 && bounds.getHeight() > 0;
    }

    /**
     * Fits stored window bounds to the available screens.
     *
     * @param requested query being submitted for evaluation
     * @return bounds adjusted to an available screen
     */
    static Rectangle2D fit(Rectangle2D requested) {
        Rectangle2D screen = Screen.getScreensForRectangle(requested).stream()
                .max(java.util.Comparator.comparingDouble(candidate -> overlap(requested, candidate.getVisualBounds())))
                .orElse(Screen.getPrimary()).getVisualBounds();
        double width = Math.min(requested.getWidth(), screen.getWidth());
        double height = Math.min(requested.getHeight(), screen.getHeight());
        double x = Math.clamp(requested.getMinX(), screen.getMinX(), screen.getMaxX() - width);
        double y = Math.clamp(requested.getMinY(), screen.getMinY(), screen.getMaxY() - height);
        return new Rectangle2D(x, y, width, height);
    }

    /**
     * Measures intersection with the supplied screen rectangle.
     *
     * @param first one of the two ordered children or operands
     * @param second one of the two ordered children or operands
     * @return intersection with the supplied screen rectangle
     */
    private static double overlap(Rectangle2D first, Rectangle2D second) {
        return Math.max(0, Math.min(first.getMaxX(), second.getMaxX()) - Math.max(first.getMinX(), second.getMinX()))
                * Math.max(0, Math.min(first.getMaxY(), second.getMaxY()) - Math.max(first.getMinY(), second.getMinY()));
    }
}
