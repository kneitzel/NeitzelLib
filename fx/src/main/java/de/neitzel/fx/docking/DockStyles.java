package de.neitzel.fx.docking;

import javafx.scene.Scene;

import java.util.Objects;

/** Adds scoped defaults before application styles, without replacing the application's theme. */
final class DockStyles {
    /** Classpath location of the default docking stylesheet. */
    private static final String DEFAULT_PATH = "/de/neitzel/fx/docking/docking.css";
    /** Bundled stylesheet used to supply the standard docking presentation. */
    private static final String DEFAULTS = Objects.requireNonNull(DockStyles.class.getResource(DEFAULT_PATH),
            "Missing docking stylesheet: " + DEFAULT_PATH).toExternalForm();

    /** Creates a dock styles instance. */
    private DockStyles() { }

    /**
     * Adds the docking stylesheet to its target scene or parent.
     *
     * @param scene JavaFX scene being installed or updated
     */
    static void install(Scene scene) {
        if (scene != null && !scene.getStylesheets().contains(DEFAULTS)) scene.getStylesheets().addFirst(DEFAULTS);
    }
}
