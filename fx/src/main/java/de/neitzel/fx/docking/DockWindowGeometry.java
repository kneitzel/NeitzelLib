package de.neitzel.fx.docking;

import javafx.animation.AnimationTimer;
import javafx.beans.InvalidationListener;
import javafx.geometry.Rectangle2D;
import javafx.stage.Stage;

import java.util.Objects;

/** Commits floating geometry only after native mouse buttons are released. */
final class DockWindowGeometry {
    /** JavaFX stage hosting the interaction. */
    private final Stage stage;
    /** Callback notified when captured window geometry commits. */
    private final Runnable onCommitted;
    /** Listener used to publish or schedule layout geometry changes. */
    private final InvalidationListener geometryChanged = observable -> changed();
    /** Listener updating geometry observation when visibility changes. */
    private final InvalidationListener visibilityChanged = observable -> watch();
    /** Pulse timer used to coalesce geometry observations. */
    private final AnimationTimer timer = new AnimationTimer() {
        /** {@inheritDoc} */
        @Override public void handle(long now) {
            if (captureIfReady()) onCommitted.run();
        }
    };
    /** Rectangle in logical screen coordinates. */
    private Rectangle2D bounds;
    /** Whether the window geometry changed since the preceding capture. */
    private boolean dirty;
    /** Whether the pulse observer is sampling the stage. */
    private boolean running;
    /** Set after listeners and UI resources have been detached. */
    private boolean disposed;

    /**
     * Creates the dock window geometry with JavaFX stage hosting the interaction, callback notified when captured window geometry commits.
     *
     * @param stage JavaFX stage hosting the interaction
     * @param onCommitted callback notified when captured window geometry commits
     */
    DockWindowGeometry(Stage stage, Runnable onCommitted) {
        this.stage = Objects.requireNonNull(stage, "stage");
        this.onCommitted = Objects.requireNonNull(onCommitted, "onCommitted");
        bounds = current();
        stage.xProperty().addListener(geometryChanged);
        stage.yProperty().addListener(geometryChanged);
        stage.widthProperty().addListener(geometryChanged);
        stage.heightProperty().addListener(geometryChanged);
        stage.showingProperty().addListener(visibilityChanged);
        stage.focusedProperty().addListener(visibilityChanged);
    }

    /**
     * Reads the screen coordinates and dimensions of the managed stage.
     *
     * @return rectangle in logical screen coordinates
     */
    Rectangle2D bounds() { return bounds; }

    /** Includes an unfinished gesture that has returned to its original frame size.
     * @return {@code true} when {@code dirty} evaluates to true
     */
    boolean hasPendingChanges() { return dirty; }

    /**
     * Completes pending geometry for a manager publication without invoking its callback.
     * A gesture returning to the same frame still completes, because child split positions may have changed.
     * @return whether a pending geometry change was committed on this capture
     */
    boolean captureIfReady() {
        if (disposed) return false;
        Rectangle2D current = current();
        if (current == null) return false;
        if (current.equals(bounds) && !dirty) {
            stop();
            return false;
        }
        NativeMouseButtons.State buttons = NativeMouseButtons.state();
        if (buttons != NativeMouseButtons.State.UP) {
            if (buttons == NativeMouseButtons.State.UNKNOWN) stop();
            return false;
        }
        bounds = current;
        dirty = false;
        stop();
        return true;
    }

    /**
     * Reads the screen coordinates and dimensions of the managed stage.
     *
     * @return the screen coordinates and dimensions of the managed stage
     */
    private Rectangle2D current() {
        double x = stage.getX();
        double y = stage.getY();
        double width = stage.getWidth();
        double height = stage.getHeight();
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(width) && Double.isFinite(height)
                && width > 0 && height > 0 ? new Rectangle2D(x, y, width, height) : null;
    }

    /** Publishes a geometry change after the stage moves or resizes. */
    private void changed() {
        dirty = true;
        watch();
    }

    /** Observes changes to the stage's window geometry. */
    private void watch() {
        if (!disposed && dirty && stage.isShowing()) {
            if (!running) {
                running = true;
                timer.start();
            }
        } else stop();
    }

    /** Stops observing stage geometry. */
    private void stop() {
        running = false;
        timer.stop();
    }

    /** Detaches listeners from the managed stage. */
    void dispose() {
        if (disposed) return;
        disposed = true;
        stop();
        stage.xProperty().removeListener(geometryChanged);
        stage.yProperty().removeListener(geometryChanged);
        stage.widthProperty().removeListener(geometryChanged);
        stage.heightProperty().removeListener(geometryChanged);
        stage.showingProperty().removeListener(visibilityChanged);
        stage.focusedProperty().removeListener(visibilityChanged);
    }
}
